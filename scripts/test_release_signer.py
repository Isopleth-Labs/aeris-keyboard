"""Exercise the manual publisher's actual Bash signer check using synthetic output."""
import os
from pathlib import Path
import shutil
import subprocess
import unittest

import yaml


class ReleaseSignerTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        root = Path(__file__).resolve().parents[1]
        path = root / ".github/workflows/github-release.yml"
        steps = yaml.safe_load(path.read_text(encoding="utf-8"))["jobs"]["publish"]["steps"]
        script = next(s["run"] for s in steps if s.get("name") == "Verify offline release")
        # Do not run signing, asset retrieval or publication in this fixture.
        start = script.index("\n", script.index("cert=$("))
        end = script.index("aapt2=$(", start)
        cls.check = "set -euo pipefail\n" + script[start:end]

    def verify(self, cert):
        result = subprocess.run(
            [shutil.which("bash"), "--noprofile", "--norc", "-s"],
            input=self.check.encode(),
            env={**os.environ, "cert": cert, "EXPECTED_CERT": "AB" * 32},
            capture_output=True,
            timeout=15,
        )
        return result.returncode

    def test_one_matching_certificate_across_schemes(self):
        digest = " certificate SHA-256 digest: " + "ab" * 32
        for prefix in ("Signer #1", "V2 Signer:", "V3.0 Signer:"):
            with self.subTest(prefix=prefix):
                self.assertEqual(self.verify(prefix + digest), 0)
        repeated = "V2 Signer:" + digest + "\nV3.0 Signer:" + digest.replace("ab", "AB")
        self.assertEqual(self.verify(repeated), 0)

    def test_reject_missing_mismatched_distinct_or_debug_signers(self):
        label = " certificate SHA-256 digest: "
        good = "Signer #1" + label + "ab" * 32
        other = "V2 Signer:" + label + "cd" * 32
        for output in (
            "", other, good + "\n" + other,
            good + "\nSigner #2" + label + "cd" * 32,
            "V2 Signer #1:" + label + "ab" * 32 + "\nV2 Signer #2:" + label + "cd" * 32,
            good + "\nV3.0 Signer:" + label + "invalid",
            "Signer #1 certificate DN: CN=Android Debug\n" + good,
        ):
            with self.subTest(output=output):
                self.assertNotEqual(self.verify(output), 0)


if __name__ == "__main__":
    unittest.main()
