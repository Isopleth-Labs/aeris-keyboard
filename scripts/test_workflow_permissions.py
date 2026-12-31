"""Check the effective GitHub token scope for every job. Requires PyYAML."""
from pathlib import Path
import unittest

import yaml


WORKFLOWS = Path(__file__).resolve().parents[1] / ".github" / "workflows"


class WorkflowPermissionsTest(unittest.TestCase):
    def test_job_permissions(self):
        workflows = sorted(p for p in WORKFLOWS.iterdir() if p.suffix in {".yaml", ".yml"})
        self.assertTrue(workflows)
        for path in workflows:
            workflow = yaml.safe_load(path.read_text(encoding="utf-8"))
            for name, job in workflow["jobs"].items():
                with self.subTest(workflow=path.name, job=name):
                    permissions = job.get("permissions", workflow.get("permissions"))
                    if (path.name, name) == ("github-release.yml", "publish"):
                        self.assertEqual(permissions, {"contents": "write"})
                        self.assertEqual(job.get("if"), "github.event_name == 'workflow_dispatch'")
                        self.assertEqual(job.get("needs"), "build-release")
                        self.assertFalse(any(step.get("uses", "").startswith("actions/checkout@")
                                             for step in job["steps"]))
                    else:
                        self.assertIn(permissions, ({}, {"contents": "read"}))


if __name__ == "__main__":
    unittest.main()
