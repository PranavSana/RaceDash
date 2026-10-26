#!/usr/bin/env python3
"""Export canonical legal assets to static HTML and the callable consent versions.

No network requests, Firebase operations, dependency installation or application execution.
"""
import argparse
import html
import json
import re
from pathlib import Path
from urllib.parse import urlparse

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "app/src/main/assets/legal"
OUTPUT = ROOT / "legal-site/public"
DOCUMENTS = {
    "privacy": "Privacy Policy", "terms": "Terms of Use", "community-guidelines": "Community Guidelines",
    "legal-notices": "Legal Notices", "account-deletion": "Account Deletion", "open-source-licences": "Open-source licences",
}
TOKENS = ("[DEVELOPER LEGAL NAME]", "[PRIVACY/SUPPORT EMAIL]", "[GOVERNING JURISDICTION]",
          "[PUBLIC PRIVACY URL]", "[PUBLIC ACCOUNT-DELETION URL]")


def paragraphs(source):
    rendered = []
    for block in re.split(r"\n\s*\n", source.strip()):
        text = html.escape(block)
        text = re.sub(r"\*\*(.+?)\*\*", r"<strong>\1</strong>", text)
        if text.startswith("#"):
            marks = len(text) - len(text.lstrip("#"))
            level = min(marks, 6)
            rendered.append(f"<h{level}>{text[marks:].strip()}</h{level}>")
        elif all(line.startswith("- ") for line in text.splitlines()):
            rendered.append("<ul>" + "".join("<li>" + line[2:] + "</li>" for line in text.splitlines()) + "</ul>")
        else:
            rendered.append("<p>" + text.replace("\n", "<br>\n") + "</p>")
    return "\n".join(rendered)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--release", action="store_true", help="Refuse unresolved identity/contact/URL configuration before publication")
    args = parser.parse_args()
    config = json.loads((SOURCE / "config.json").read_text())
    unresolved = [key for key in TOKENS if not config.get(key) or config[key] == key or "[" in config[key]]
    if args.release:
        if unresolved:
            parser.error("Release blockers in canonical legal config: " + ", ".join(unresolved))
        if not re.fullmatch(r"[^\s@<>]+@[^\s@<>]+\.[^\s@<>]+", config[TOKENS[1]]):
            parser.error("Configure a valid public support email")
        for key in TOKENS[3:]:
            url = urlparse(config[key])
            if url.scheme != "https" or not url.netloc or url.username or url.password:
                parser.error("Configure a public HTTPS URL for " + key)
    OUTPUT.mkdir(parents=True, exist_ok=True)
    # Versions are exported from the same canonical configuration as the Android gate.
    (ROOT / "functions/legal_versions.json").write_text(json.dumps({key: config[key] for key in ("termsVersion", "guidelinesVersion")}, indent=2) + "\n")
    links = '<a href="index.html">RaceDash Legal</a> · ' + ' · '.join(f'<a href="{slug}.html">{title}</a>' for slug, title in DOCUMENTS.items())
    email = config[TOKENS[1]]
    contact = html.escape(email)
    if re.fullmatch(r"[^\s@<>]+@[^\s@<>]+\.[^\s@<>]+", email):
        contact = '<a href="mailto:' + html.escape(email, quote=True) + '?subject=RaceDash%20privacy%20or%20account%20deletion">' + contact + '</a>'
    identity = html.escape(config[TOKENS[0]])
    banner = '<aside>Draft source — release contact and public URLs are not yet configured. This site has not been published.</aside>' if unresolved else ''
    def page(title, body):
        return f'''<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="color-scheme" content="dark light"><title>{html.escape(title)} — RaceDash</title><link rel="stylesheet" href="styles.css"></head>
<body><header><nav aria-label="Legal documents">{links}</nav></header><main>{banner}{body}</main>
<footer><p>RaceDash — {identity}</p><p>Privacy/support and external account-deletion requests: {contact}</p><p><a href="account-deletion.html">Request account and data deletion</a></p><p>Unofficial and independent. Not associated with the Formula 1 companies, teams or drivers. Third-party rights remain with their owners.</p></footer></body></html>\n'''
    for slug, title in DOCUMENTS.items():
        text = (SOURCE / (slug + ".md")).read_text().replace("{{EFFECTIVE_DATE}}", config["effectiveDate"])
        for key in TOKENS:
            text = text.replace(key, config[key])
        (OUTPUT / (slug + ".html")).write_text(page(title, paragraphs(text)))
    body = '<h1>RaceDash Privacy &amp; Legal</h1><p>Read our policies or request account deletion without installing or signing in to RaceDash.</p><p><a class="action" href="account-deletion.html">Account and data deletion</a></p><ul>' + ''.join(f'<li><a href="{slug}.html">{title}</a></li>' for slug, title in DOCUMENTS.items()) + '</ul>'
    (OUTPUT / "index.html").write_text(page("Privacy & Legal", body))
    (OUTPUT / "styles.css").write_text('''*{box-sizing:border-box}body{margin:0;background:#101012;color:#ededf0;font:16px/1.7 system-ui,sans-serif}header,main,footer{max-width:780px;margin:auto;padding:24px}nav{font-size:.85rem}a{color:#ff6964;text-underline-offset:3px;overflow-wrap:anywhere}a:focus-visible{outline:2px solid currentColor;outline-offset:4px}h1,h2,h3{line-height:1.25;color:inherit}h1{font-size:2rem}h2{font-size:1.25rem;margin-top:2rem}p,li{overflow-wrap:anywhere}footer{border-top:1px solid #48484d;font-size:.85rem}aside{border:1px solid #a16835;padding:16px;margin-bottom:24px}.action{display:inline-block;padding:12px;border:1px solid currentColor;border-radius:6px}@media(prefers-color-scheme:light){body{background:#fafafa;color:#242428}a{color:#a41712}footer{border-color:#ccc}}\n''')
    print("Prepared local legal site source and callable version configuration. No publication performed.")


if __name__ == "__main__":
    main()
