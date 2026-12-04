import json
from pathlib import Path
import tempfile
import unittest
from configure_firebase import configure


class ConfigurationTest(unittest.TestCase):
    def fixture(self, root, project="demo", package="com.rodic.site"):
        android = root / "android.json"
        account = root / "account.json"
        android.write_text(json.dumps({"project_info": {"project_id": "demo", "project_number": "123"}, "client": [{"client_info": {"android_client_info": {"package_name": package}, "mobilesdk_app_id": "1:123:android:test"}, "api_key": [{"current_key": "test-api-key"}]}]}))
        account.write_text(json.dumps({"type": "service_account", "project_id": project, "private_key": "FAKE_TEST_SECRET", "client_email": "test@example.invalid"}))
        return android, account

    def test_private_material_stays_out_of_android_properties(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            configure(*self.fixture(root), root)
            self.assertNotIn("FAKE_TEST_SECRET", (root/".runtime/firebase.properties").read_text())
            self.assertEqual(0o700, (root/".runtime").stat().st_mode & 0o777)
            self.assertFalse((root/".runtime/secrets/firebase.json").exists())
            self.assertEqual(0o600, (root/".runtime/firebase.properties").stat().st_mode & 0o777)

    def test_mismatched_project_writes_nothing(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            with self.assertRaises(ValueError): configure(*self.fixture(root, project="other"), root)
            self.assertFalse((root/".runtime").exists())

    def test_wrong_package_writes_nothing(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            with self.assertRaises(ValueError): configure(*self.fixture(root, package="other.package"), root)
            self.assertFalse((root/".runtime").exists())


if __name__ == "__main__": unittest.main()
