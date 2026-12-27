import re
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
        self.assertEqual("${pluginBindPermission}", service.get(permission))
        self.assertIn(
            "${pluginBindPermission}",
            {permission.get(name) for permission in manifest.findall("./uses-permission")},
        )

        build_script_path = Path(__file__).resolve().parents[2] / "app" / "build.gradle.kts"
        build_script = build_script_path.read_text(encoding="utf-8")
        self.assertRegex(
            build_script,
            r'manifestPlaceholders\["pluginBindPermission"\]\s*=\s*'
            r'"com\.weartak\.plugin\.permission\.BIND_PLUGIN"',
        )
        dev_variant = build_script.split('create("dev")', maxsplit=1)[1]
        self.assertRegex(
            dev_variant,
            r'manifestPlaceholders\["pluginBindPermission"\]\s*=\s*'
            r'"com\.weartak\.wearos\.dev\.permission\.BIND_PLUGIN"',
        )


if __name__ == "__main__":
    unittest.main()
