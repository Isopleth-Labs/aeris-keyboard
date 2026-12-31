import os
import re
import subprocess
import json

PATTERNS = {
    "AWS_KEY": r"(?i)\b(AKIA[0-9A-Z]{16})\b",
    "GOOGLE_API_KEY": r"\b(AIza[0-9A-Za-z\\-_]{35})\b",
    "GITHUB_TOKEN": r"\b(gh[pousr]_[A-Za-z0-9_]{36,255}|github_pat_[A-Za-z0-9_]{22,255})\b",
    "SLACK_TOKEN": r"\b(xox[baprs]-[0-9a-zA-Z]{10,48})\b",
    "PRIVATE_KEY_BLOCK": r"-----BEGIN (?:RSA |EC |DSA |OPENSSH )?PRIVATE KEY-----",
    "SERVICE_ACCOUNT": r'"type":\s*"service_account"',
    "CREDENTIAL_URL": r"https?://[a-zA-Z0-9_]+:[^@\s]+@",
    "WIFI_ADB_ENDPOINT": r"\b192\.168\.\d{1,3}\.\d{1,3}:\d{4,5}\b",
    "PASSWORD_ASSIGNMENT": r"""(?i)\b(password|passwd|pwd|secret|api_key|apikey|auth_token)\s*[:=]\s*['"][^'"\s]{4,}['"]""",
    "PERSONAL_PATH_WIN": r"""(?i)[a-z]:\\users\\[a-z0-9_.-]+""",
    "PERSONAL_PATH_UNIX": r"""/(?:home|Users)/[a-zA-Z0-9_.-]+""",
    "GENERIC_SECRET_KEY": r"""(?i)\b(?:client_secret|clientsecret)\s*[:=]\s*['"][a-zA-Z0-9-_]{8,}['"]""",
}

COMPILED_PATTERNS = {name: re.compile(pat) for name, pat in PATTERNS.items()}

# Report only location and category. Even partial snippets can expose a second
# credential, and unrelated words elsewhere on the line must not hide a match.
def scan_text(content, source_name):
    return [
        {"source": source_name, "line": number, "type": name, "masked_snippet": "[REDACTED]"}
        for number, line in enumerate(content.splitlines(), 1)
        for name, pattern in COMPILED_PATTERNS.items()
        for _ in pattern.finditer(line)
    ]


def main():
    print("=== STARTING FAST SECURITY AUDIT ===", flush=True)
    all_findings = []
    scan_errors = 0

    def count_walk_error(_error):
        nonlocal scan_errors
        scan_errors += 1

    # 1. Check Full Git Commit History
    print("[1/2] Scanning Git commit history...", flush=True)
    try:
        log_res = subprocess.run(
            ["git", "log", "--no-ext-diff", "--no-textconv", "-p", "--all"],
            capture_output=True, text=True, encoding="utf-8", errors="replace"
        )
    except OSError:
        scan_errors += 1
    else:
        if log_res.returncode:
            scan_errors += 1
        else:
            all_findings.extend(scan_text(log_res.stdout, "GIT_HISTORY"))
            print(f"  -> History scanned, {len(all_findings)} raw hits", flush=True)

    # 2. Check Working Directory Source Files
    print("[2/2] Scanning workspace files...", flush=True)
    skip_dirs = {
        ".git", ".gradle", "build", ".venv", ".venv-directml", "__pycache__",
        "backups", ".idea", "node_modules", "prediction-data", "training",
        "language-packs", "dist", ".agent", ".agents"
    }
    worktree_count = 0
    for root, dirs, files in os.walk(".", onerror=count_walk_error):
        dirs[:] = [d for d in dirs if d not in skip_dirs]
        for f in files:
            if any(f.endswith(ext) for ext in [".png", ".jpg", ".webp", ".onnx", ".jar", ".zip", ".tar", ".gz", ".apk", ".bin", ".bundle"]):
                continue
            full_path = os.path.normpath(os.path.join(root, f))
            try:
                if os.path.islink(full_path) or os.path.getsize(full_path) > 1024 * 1024:
                    continue
                with open(full_path, "r", encoding="utf-8", errors="replace") as fh:
                    content = fh.read()
                    worktree_count += 1
                    all_findings.extend(scan_text(content, f"FILE:{full_path}"))
            except OSError:
                scan_errors += 1

    print(f"  -> Workspace scanned {worktree_count} files. Total raw hits: {len(all_findings)}", flush=True)

    # Summarize findings by type
    summary = {}
    for f in all_findings:
        t = f["type"]
        summary[t] = summary.get(t, 0) + 1

    print("=== SUMMARY BY CATEGORY ===", flush=True)
    for t, c in summary.items():
        print(f"  {t}: {c}", flush=True)

    with open("scripts/audit_results_summary.json", "w", encoding="utf-8") as out:
        json.dump({"scan_errors": scan_errors, "summary": summary, "sample_findings": all_findings[:50]}, out, indent=2)

    # Filter critical findings: AWS, Google API, GitHub, Slack, Private Keys, Service Accounts, Wi-Fi ADB
    critical_findings = [f for f in all_findings if f["type"] not in ["PERSONAL_PATH_WIN", "PERSONAL_PATH_UNIX"]]
    print(f"Critical / High findings (excluding personal path strings): {len(critical_findings)}", flush=True)
    with open("scripts/critical_findings.json", "w", encoding="utf-8") as out:
        json.dump(critical_findings, out, indent=2)

    if scan_errors:
        print(f"Audit incomplete, {scan_errors} read errors", flush=True)
        return 1
    print("=== AUDIT COMPLETE ===", flush=True)
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
