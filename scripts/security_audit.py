import os
import re
import subprocess
import json
import sys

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

# Whitelist safe patterns/test strings/doc references
SAFE_ALLOWLIST = [
    "example", "placeholder", "test", "dummy", "fake", "sample",
    "REDACTED", "00000000", "xxx", "password-safe", "your_password",
    "mypassword", "mock", "dummy_pass", "test_pass", "passwordtype",
    "numeric password", "inputtype.type_text_variation_password"
]

def is_safe_false_positive(matched_val, line):
    lower_line = line.lower()
    for item in SAFE_ALLOWLIST:
        if item in lower_line:
            return True
    return False

def scan_text(content, source_name):
    findings = []
    lines = content.splitlines()
    for idx, line in enumerate(lines, 1):
        for pat_name, pat in COMPILED_PATTERNS.items():
            matches = pat.findall(line)
            if matches:
                for m in matches:
                    matched_val = m if isinstance(m, str) else m[0]
                    if is_safe_false_positive(matched_val, line):
                        continue
                    # mask actual value for security
                    masked_val = matched_val[:4] + "[REDACTED]" if len(matched_val) > 4 else "[REDACTED]"
                    findings.append({
                        "source": source_name,
                        "line": idx,
                        "type": pat_name,
                        "masked_snippet": line[:120].replace(matched_val, masked_val) if matched_val in line else "[REDACTED_LINE]"
                    })
    return findings

def main():
    print("=== STARTING FAST SECURITY AUDIT ===", flush=True)
    all_findings = []

    # 1. Check Full Git Commit History
    print("[1/2] Scanning Git commit history...", flush=True)
    log_res = subprocess.run(["git", "log", "-p", "--all"], capture_output=True, text=True, errors="ignore")
    history_findings = scan_text(log_res.stdout, "GIT_HISTORY")
    all_findings.extend(history_findings)
    print(f"  -> History scan complete: {len(history_findings)} raw hits", flush=True)

    # 2. Check Working Directory Source Files
    print("[2/2] Scanning workspace files...", flush=True)
    skip_dirs = {
        ".git", ".gradle", "build", ".venv", ".venv-directml", "__pycache__",
        "backups", ".idea", "node_modules", "prediction-data", "training",
        "language-packs", "dist", ".agent", ".agents"
    }
    worktree_count = 0
    for root, dirs, files in os.walk("."):
        dirs[:] = [d for d in dirs if d not in skip_dirs]
        for f in files:
            if any(f.endswith(ext) for ext in [".png", ".jpg", ".webp", ".onnx", ".jar", ".zip", ".tar", ".gz", ".apk", ".bin", ".bundle"]):
                continue
            full_path = os.path.normpath(os.path.join(root, f))
            try:
                if os.path.getsize(full_path) > 1024 * 1024:
                    continue
                with open(full_path, "r", encoding="utf-8", errors="ignore") as fh:
                    content = fh.read()
                    worktree_count += 1
                    all_findings.extend(scan_text(content, f"FILE:{full_path}"))
            except Exception:
                pass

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
        json.dump({"summary": summary, "sample_findings": all_findings[:50]}, out, indent=2)

    # Filter critical findings: AWS, Google API, GitHub, Slack, Private Keys, Service Accounts, Wi-Fi ADB
    critical_findings = [f for f in all_findings if f["type"] not in ["PERSONAL_PATH_WIN", "PERSONAL_PATH_UNIX"]]
    print(f"Critical / High findings (excluding personal path strings): {len(critical_findings)}", flush=True)
    with open("scripts/critical_findings.json", "w", encoding="utf-8") as out:
        json.dump(critical_findings, out, indent=2)

    print("=== AUDIT COMPLETE ===", flush=True)

if __name__ == "__main__":
    main()
