const assert = require("node:assert/strict")
const { test } = require("node:test")

const host = process.env.FIREBASE_DATABASE_EMULATOR_HOST
const authHost = process.env.FIREBASE_AUTH_EMULATOR_HOST
assert.match(host ?? "", /^127\.0\.0\.1:\d+$/)
assert.match(authHost ?? "", /^127\.0\.0\.1:\d+$/)
const namespace = "demo-racedash-rules-default-rtdb"

function request(path, { method = "GET", value, token } = {}) {
    const url = new URL(`http://${host}/${path}.json`)
    url.searchParams.set("ns", namespace)
    if (token && token !== "owner") url.searchParams.set("auth", token)
    return fetch(url, {
        method,
        headers: {
            ...(value === undefined ? {} : { "Content-Type": "application/json" }),
            ...(token === "owner" ? { Authorization: "Bearer owner" } : {}),
        },
        body: value === undefined ? undefined : JSON.stringify(value),
    })
}

test("public RTDB paths, archive boundaries and denied client writes", async () => {
    // This isolated namespace does not inherit the demo project's rules.
    const rules = require("../../database.rules.json")
    const installed = await request(".settings/rules", { method: "PUT", token: "owner", value: rules })
    assert.equal(installed.status, 200)
    const setup = await request("", { method: "PUT", token: "owner", value: {
        meta: { activeSeason: { year: 2027 } },
        season_2026: { live_data: { calendar: [{ round: 1 }] }, bff_meta: { final: true, roundMap: { 1: 1 } } },
        season_2027: { live_data: { lastUpdated: "2027-02-15T10:00:00" } },
        archive: { 2024: { wetRaces: { 1: true }, telemetryByRound: { 1: { meetingKey: 1 } } } },
        bff_meta: { lock: { owner: "job", expiresAt: 1 } },
    } })
    assert.equal(setup.status, 200)

    const signup = await fetch(`http://${authHost}/identitytoolkit.googleapis.com/v1/accounts:signUp?key=demo-key`, {
        method: "POST", headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ returnSecureToken: true }),
    })
    assert.equal(signup.status, 200)
    const { idToken } = await signup.json()
    assert.ok(idToken)

    for (const path of ["meta/activeSeason", "season_2026/live_data/calendar", "season_2026/bff_meta/final",
        "season_2027/live_data", "season_2026/live_data/careers", "season_2026/live_data/seasonPreview",
        "archive/2024/telemetryByRound/1", "archive/2024/wetRaces"]) {
        assert.equal((await request(path)).status, 200, path)
        for (const token of [undefined, idToken]) {
            assert.equal((await request(path, { method: "PUT", value: "tampered", token })).status, 401, `${path} (${token ? "signed in" : "guest"})`)
        }
    }

    const wetRaces = await request("archive/2024/wetRaces")
    const wetIndex = await wetRaces.json()
    assert.equal(wetIndex[1], true)

    for (const path of ["", "archive/2024/telemetryByRound", "bff_meta/lock", "season_2026",
        "season_2026/bff_meta/roundMap", "private/live_data", "archive/foo/telemetryByRound/1", "archive/foo/wetRaces"]) {
        assert.equal((await request(path)).status, 401, path)
    }
})
