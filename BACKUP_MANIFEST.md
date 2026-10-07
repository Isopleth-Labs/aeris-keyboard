# Aeris Keyboard — Local Backup Manifest

**Creation Timestamp:** 2026-10-07T17:15:00+05:30  
**Repository Name:** Aeris Keyboard (`com.aeris.keyboard`)  
**Base Head SHA:** `f7bf532203c875c5fd5e14fcd9c50d09cc3ed359`  
**Migration Branch:** `migration/account-handoff-2026-10`  
**All Branches Preserved:** `bisect-a`, `bisect-b`, `bisect-c`, `master`, `migration/account-handoff-2026-10`  
**All Tags Preserved:** `milestone-1-gesture-engine`  

---

## 1. Backup Artifacts & Checksums

| Artifact | Relative Path | Size | SHA256 Checksum |
| :--- | :--- | :--- | :--- |
| **Complete Git History Bundle** | `backups/aeris-full-history.bundle` | ~5.8 MB | `42A59783F43D662F547935F2C8EF206737F5EB9E59EF006646E632B0C62A32C4` |

---

## 2. Bundle Verification Status

```text
Command: git bundle verify backups/aeris-full-history.bundle
Result: OK
Verified Refs:
  - 5cd091a42e2144c38d76260d6b6e0ff91de31190 refs/heads/bisect-a
  - 0891144561b426e9c6b00c2a31b03ceeb6c1c80f refs/heads/bisect-b
  - f7bf532203c875c5fd5e14fcd9c50d09cc3ed359 refs/heads/bisect-c
  - f00bc6643f453158f3d9f8c022f8e4b035b060c3 refs/heads/master
  - f7bf532203c875c5fd5e14fcd9c50d09cc3ed359 refs/heads/migration/account-handoff-2026-10
  - 7f653ece02b5f47df1972c947a47892d99c1ff10 refs/tags/milestone-1-gesture-engine
  - f7bf532203c875c5fd5e14fcd9c50d09cc3ed359 HEAD
Integrity: COMPLETE REPOSITORY HISTORY PRESERVED
```

---

## 3. How to Restore from Bundle

To clone or restore the repository on any new workstation or account from this bundle:
```bash
# 1. Clone full repository from bundle
git clone backups/aeris-full-history.bundle aeris-restored

# 2. Navigate to restored repo and verify all branches
cd aeris-restored
git branch -a
git log --oneline -n 10
```

---

## 4. Security & Sanitization State

- **Signing Material:** Zero private keystores, certificates, or `.jks` files are embedded in the bundle.
- **Local Configuration:** `local.properties` (containing local machine SDK paths) has been untracked from Git tracking and excluded via `.gitignore`.
- **Credentials:** No API keys, cloud tokens, or passwords exist in the commit history or backup bundle.
- **Privacy:** All ephemeral traces, heapdumps, scratch window dumps, and raw touch recordings are excluded.
