import unittest
import xml.etree.ElementTree as ET
from pathlib import Path


class HostCompatibilityManifestTest(unittest.TestCase):
    def test_host_visibility_and_signature_permission_remain_declared(self):
        manifest_path = Path(__file__).resolve().parents[2] / "app" / "src" / "main" / "AndroidManifest.xml"
        manifest = ET.parse(manifest_path).getroot()
        name = "{http://schemas.android.com/apk/res/android}name"
        permission = "{http://schemas.android.com/apk/res/android}permission"
        packages = {package.get(name) for package in manifest.findall("./queries/package")}
        self.assertTrue({
            "com.weartak.wearos",
            "com.aitech.weartak_civ",
            "com.aitech.weartak_civ.dev",
            "com.aitech.weartak_civ.nearbyfixture",
            "com.aitech.weartak_civ.ditto.diagnostics.fixture",
        }.issubset(packages))
        service = manifest.find("./application/service[@%s='.OpenVpnPluginService']" % name)
        self.assertIsNotNone(service)
        self.assertEqual("com.weartak.plugin.permission.BIND_PLUGIN", service.get(permission))


if __name__ == "__main__":
    unittest.main()
