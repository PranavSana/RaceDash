"""Read-only Community release gate. No documents, callable invocations or deployments."""
import argparse
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
REGION = "asia-southeast1"


def signature(index):
    group = index.get("collectionGroup") or index["name"].split("/collectionGroups/")[1].split("/")[0]
    fields = [(f["fieldPath"], f.get("order", f.get("arrayConfig"))) for f in index["fields"]]
    # Firestore appends the document name in the final sort direction by default.
    if fields[-1][0] != "__name__":
        fields.append(("__name__", fields[-1][1]))
    return group, index["queryScope"], tuple(fields)


def gaps(rules, functions, indexes):
    if rules.strip() != (ROOT / "firestore.rules").read_text().strip():
        yield "Live Firestore rules differ from checkout. Review owner access and deletion locks."
    main = (ROOT / "functions/main.py").read_text()
    expected = set(re.findall(r"^@(?:https_fn.on_call|scheduler_fn.on_schedule)\(.*\)\ndef (\w+)\(", main, re.M))
    if not {"prepareRaceTracking", "processCommunityDeletions"} <= expected:
        raise ValueError("Could not identify Community entry points")
    active = {f["name"].split("/")[-1] for f in functions if f["state"] == "ACTIVE"}
    for name in sorted(expected - active):
        yield f"Missing or inactive Function in {REGION}: {name}"
    ready = {signature(i) for i in indexes if i["state"] == "READY"}
    for index in json.loads((ROOT / "firestore.indexes.json").read_text())["indexes"]:
        key = signature(index)
        if key not in ready:
            yield f"Missing or unready composite index: {key}"


def inspect(project):
    import google.auth
    from google.auth.transport.requests import AuthorizedSession

    credentials, _ = google.auth.default(scopes=["https://www.googleapis.com/auth/cloud-platform"])
    with AuthorizedSession(credentials) as session:
        def get(url, **params):
            response = session.get(url, params=params, timeout=30)
            response.raise_for_status()
            return response.json()

        def pages(url, key):
            token = None
            while True:
                params = {"pageToken": token}
                if key == "functions":
                    params["fields"] = "functions(name,state),nextPageToken"
                page = get(url, **params)
                yield from page.get(key, [])
                token = page.get("nextPageToken")
                if not token:
                    return

        api = "https://firebaserules.googleapis.com/v1"
        release = get(f"{api}/projects/{project}/releases/cloud.firestore")
        files = get(f"{api}/{release['rulesetName']}")["source"]["files"]
        functions = pages(f"https://cloudfunctions.googleapis.com/v2/projects/{project}/locations/{REGION}/functions",
                          "functions")
        indexes = pages(f"https://firestore.googleapis.com/v1/projects/{project}/databases/(default)/collectionGroups/-/indexes",
                        "indexes")
        return list(gaps("\n".join(f["content"] for f in files), functions, indexes))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--project", required=True)
    project = parser.parse_args().project
    if not re.fullmatch(r"[a-z][a-z0-9-]{4,28}[a-z0-9]", project):
        parser.error("Specify a Firebase project ID.")
    problems = inspect(project)
    for problem in problems:
        print(problem)
    if problems:
        raise SystemExit(f"Community release blocked for {project}.")
    print(f"{project}: matching Firestore rules, ACTIVE Function names and READY composite indexes.")
