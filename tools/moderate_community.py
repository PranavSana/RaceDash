#!/usr/bin/env python3
"""Trusted operator CLI. Requires explicit project; mutations are previews unless --apply.

Use Application Default Credentials belonging to an authorized operator. Never distribute
these credentials with the Android app. This imports the same moderation/deletion helpers
as Cloud Functions, without importing/deploying the callable entry point.
"""
import argparse
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "functions"))
from firebase_admin import initialize_app, firestore
from community_safety import (
    identifier, text_value, archive_ref, change_content, change_list, suspend_account,
    request_deletion, retry_deletion, continue_deletion,
)


def output(value):
    print(json.dumps(value, indent=2, default=str))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--project", required=True, help="Exact Firebase project ID; never inferred")
    parser.add_argument("--apply", action="store_true", help="Execute the selected mutation")
    parser.add_argument("--operator", help="Operator/audit identity; required for mutations with --apply")
    parser.add_argument("--reason", help="Moderation/request reason (max 500 UTF-16 units)")
    commands = parser.add_subparsers(dest="command", required=True)
    reports = commands.add_parser("reports", help="List newest private reports")
    reports.add_argument("--limit", type=int, default=25)
    reports.add_argument("--after", help="Report ID returned as nextCursor by the previous page")
    inspect = commands.add_parser("inspect-report", help="Inspect private report, target and moderation archive")
    inspect.add_argument("report_id")
    resolve = commands.add_parser("resolve-report", help="Record a private decision after reviewing a report")
    resolve.add_argument("report_id")
    resolve.add_argument("--decision", required=True, choices=("no-action", "action-taken"))
    for kind in ("review", "comment"):
        for action in ("hide", "restore", "remove"):
            command = commands.add_parser(f"{action}-{kind}")
            command.add_argument("race_id")
            command.add_argument("review_id")
            if kind == "comment":
                command.add_argument("comment_id")
    for action in ("hide", "restore", "remove"):
        commands.add_parser(f"{action}-list").add_argument("list_id")
    for action in ("suspend", "unsuspend", "deletion-status", "deletion-retry", "delete-verified-account"):
        command = commands.add_parser(action)
        command.add_argument("uid")
        if action == "delete-verified-account":
            command.add_argument("--verified-request", required=True,
                                 help="Private case reference documenting independently verified account ownership")
    args = parser.parse_args()
    read_only = args.command in ("reports", "inspect-report", "deletion-status")
    if args.apply and not read_only and (not args.operator or not args.reason):
        parser.error("--apply requires --operator and --reason")
    if args.reason:
        args.reason = text_value(args.reason, required=True)
    if args.operator:
        args.operator = text_value(args.operator, required=True)
    if args.command == "reports" and not 1 <= args.limit <= 100:
        parser.error("--limit must be between 1 and 100")
    initialize_app(options={"projectId": args.project})
    store = firestore.client()
    if args.command == "reports":
        query = store.collection("communityReports").order_by("createdAt", direction=firestore.Query.DESCENDING)
        if args.after:
            cursor = store.collection("communityReports").document(identifier(args.after)).get()
            if not cursor.exists:
                parser.error("Cursor no longer exists; restart the report listing")
            query = query.start_after(cursor)
        docs = list(query.limit(args.limit).stream())
        output({"reports": [{"id": doc.id, **doc.to_dict()} for doc in docs],
                "nextCursor": docs[-1].id if len(docs) == args.limit else None})
        return
    if args.command == "inspect-report":
        report = store.collection("communityReports").document(identifier(args.report_id)).get().to_dict()
        if not report:
            parser.error("Report does not exist")
        target = store.document(report["targetPath"])
        output({"report": report, "target": target.get().to_dict(),
                "archive": archive_ref(store, target).get().to_dict() if report["targetType"] != "user" else None})
        return
    if args.command == "deletion-status":
        output(store.collection("communityDeletionJobs").document(identifier(args.uid)).get().to_dict())
        return
    if args.command == "resolve-report":
        target = store.collection("communityReports").document(identifier(args.report_id))
        report = target.get().to_dict()
        if not report:
            parser.error("Report does not exist")
        output({"project": args.project, "action": args.command, "reportId": target.id,
                "priorStatus": report.get("status"), "decision": args.decision, "apply": args.apply})
        if args.apply:
            @firestore.transactional
            def resolve_report(tx):
                current = target.get(transaction=tx).to_dict()
                if not current:
                    parser.error("Report no longer exists")
                if current.get("status") == "resolved":
                    return  # Retrying a decision must not overwrite its audit record.
                tx.update(target, {"status": "resolved", "resolution": args.decision,
                                   "resolutionReason": args.reason, "resolvedBy": args.operator,
                                   "resolvedAt": firestore.SERVER_TIMESTAMP})
            resolve_report(store.transaction())
    elif args.command.endswith("-list"):
        target = store.collection("communityFanLists").document(identifier(args.list_id))
        output({"project": args.project, "action": args.command, "path": target.path,
                "before": target.get().to_dict(), "apply": args.apply})
        if args.apply:
            change_list(store, target, args.command.split("-", 1)[0], reason=args.reason, operator=args.operator)
    elif args.command.endswith(("-review", "-comment")):
        target = store.collection("communityRaces").document(identifier(args.race_id)).collection("reviews").document(identifier(args.review_id))
        if args.command.endswith("-comment"):
            target = target.collection("comments").document(identifier(args.comment_id))
        output({"project": args.project, "action": args.command, "path": target.path,
                "before": target.get().to_dict(), "apply": args.apply})
        if args.apply:
            change_content(store, target, args.command.split("-", 1)[0], reason=args.reason, operator=args.operator)
    else:
        uid = identifier(args.uid)
        output({"project": args.project, "action": args.command, "uid": uid, "apply": args.apply,
                "account": store.collection("communityAccounts").document(uid).get().to_dict(),
                "deletion": store.collection("communityDeletionJobs").document(uid).get().to_dict()})
        if args.apply:
            if args.command in ("suspend", "unsuspend"):
                suspend_account(store, uid, args.command == "suspend", args.reason, args.operator)
            elif args.command == "deletion-retry":
                retry_deletion(store, uid)
                continue_deletion(store, uid)
            elif args.command == "delete-verified-account":
                request_deletion(store, uid, channel="verified-external",
                                 verification=text_value(f"{args.operator}: {args.verified_request}: {args.reason}", required=True))
    output({"status": "applied" if args.apply else "preview only; add --apply to execute"})


if __name__ == "__main__":
    main()
