"""Run with python -m unittest discover -s scripts -p test_security_audit.py."""
import io
import json
import os
import subprocess
import tempfile
import unittest
from contextlib import redirect_stdout
from pathlib import Path
from unittest.mock import patch

import security_audit as audit


class SecurityAuditTest(unittest.TestCase):
    def test_reports_contain_no_source_text_or_neighbouring_values(self):
        value = "synthetic_" + "only"
        source = "password" + f' = "{value}" # adjacent private text'
        found = audit.scan_text(source, "synthetic")
        self.assertEqual(["PASSWORD_ASSIGNMENT"], [item["type"] for item in found])
        self.assertNotIn(value, json.dumps(found))
        self.assertNotIn("adjacent", json.dumps(found))

    def test_unrelated_comment_does_not_suppress_match(self):
        self.assertTrue(audit.scan_text("secret" + ' = "invented" # test', "synthetic"))

    def run_scan(self, git_status=0, unreadable=False, walk=os.walk):
        with tempfile.TemporaryDirectory() as folder:
            previous = os.getcwd()
            try:
                os.chdir(folder)
                Path("scripts").mkdir()
                Path("fixture.txt").write_text("synthetic", encoding="utf-8")
                result = subprocess.CompletedProcess(["git"], git_status, "", "private error")
                output = io.StringIO()
                with (
                    patch.object(audit.subprocess, "run", return_value=result),
                    patch.object(os, "walk", walk),
                    redirect_stdout(output),
                ):
                    if unreadable:
                        with patch.object(os.path, "getsize", side_effect=PermissionError("private path")):
                            status = audit.main()
                    else:
                        status = audit.main()
                report = Path("scripts/audit_results_summary.json").read_text(encoding="utf-8")
                self.assertNotIn("private", output.getvalue() + report)
                return status, json.loads(report)
            finally:
                os.chdir(previous)

    def test_unreadable_files_mark_scan_incomplete(self):
        status, report = self.run_scan(unreadable=True)
        self.assertNotEqual(0, status)
        self.assertEqual(1, report["scan_errors"])

    def test_failed_history_scan_is_not_success(self):
        status, report = self.run_scan(git_status=1)
        self.assertNotEqual(0, status)
        self.assertEqual(1, report["scan_errors"])

    def test_complete_scan_succeeds(self):
        status, report = self.run_scan()
        self.assertEqual(0, status)
        self.assertEqual(0, report["scan_errors"])

    def test_directory_walk_errors_are_counted(self):
        def denied(_root, onerror):
            onerror(PermissionError("private path"))
            return []

        status, report = self.run_scan(walk=denied)
        self.assertEqual(1, status)
        self.assertEqual(1, report["scan_errors"])
