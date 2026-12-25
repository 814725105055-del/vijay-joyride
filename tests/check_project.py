"""Fast project integrity checks; not a substitute for compiling or device tests."""
from pathlib import Path
import unittest
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[1]
NS = "{http://schemas.android.com/apk/res/android}"

class ProjectChecks(unittest.TestCase):
    def test_parse_resources(self):
        for p in list((ROOT / "app/src/main").rglob("*.xml"))+list((ROOT / "frontend/src/main").rglob("*.xml")):
            ET.parse(p)

    def test_manifest_permissions(self):
        root = ET.parse(ROOT / "app/src/main/AndroidManifest.xml").getroot()
        permissions = {x.attrib[NS + "name"] for x in root.findall("uses-permission")}
        self.assertEqual(permissions, {"android.permission.INTERNET", "android.permission.RECORD_AUDIO", "android.permission.FOREGROUND_SERVICE", "android.permission.FOREGROUND_SERVICE_MICROPHONE", "android.permission.POST_NOTIFICATIONS", "android.permission.READ_CONTACTS"})
        app = root.find("application")
        self.assertEqual(app.attrib[NS+"usesCleartextTraffic"], "false")
        self.assertEqual(app.attrib[NS+"allowBackup"], "false")
        self.assertEqual(app.find("service").attrib[NS+"permission"], "android.permission.BIND_ACCESSIBILITY_SERVICE")

    def test_service_capabilities(self):
        controls = ET.parse(ROOT / "frontend/src/main/res/xml/controls.xml").getroot()
        self.assertEqual(controls.attrib[NS+"canTakeScreenshot"], "false")
        self.assertEqual(controls.attrib[NS+"canRetrieveWindowContent"], "true")

    def test_endpoints(self):
        s = (ROOT/"backend/src/main/java/com/vijay/joyride/AiClient.java").read_text()
        self.assertIn("https://api.openai.com/v1/responses", s)
        self.assertIn("https://generativelanguage.googleapis.com/v1beta/models/", s)
        self.assertIn("setInstanceFollowRedirects(false)", s)
        self.assertNotIn("chatgpt.com/backend-api", s)

    def test_launcher_visibility(self):
        root = ET.parse(ROOT / "app/src/main/AndroidManifest.xml").getroot()
        queries=root.find("queries")
        self.assertTrue(any(intent.find("action").attrib[NS+"name"]=="android.intent.action.MAIN"
            and intent.find("category") is not None
            and intent.find("category").attrib[NS+"name"]=="android.intent.category.LAUNCHER"
            for intent in queries.findall("intent")))
        self.assertTrue(any(intent.find("action").attrib[NS+"name"]=="android.intent.action.MAIN"
            and intent.find("category") is not None
            and intent.find("category").attrib[NS+"name"]=="android.intent.category.HOME"
            for intent in queries.findall("intent")))
        self.assertNotIn("android.permission.QUERY_ALL_PACKAGES", (ROOT/"app/src/main/AndroidManifest.xml").read_text())

    def test_privacy_minimization(self):
        base = ROOT/"backend/src/main/java/com/vijay/joyride"
        client = (base/"AiClient.java").read_text()
        self.assertNotIn("input_image",client)
        self.assertNotIn("inline_data",client)
        self.assertNotIn("Bitmap",client)
        self.assertNotIn("takeScreenshot", (base/"JoyControls.java").read_text())
        self.assertIn("PrivacyPolicy.cloudTextAllowed",client)
        main = (ROOT/"frontend/src/main/java/com/vijay/joyride/MainActivity.java").read_text()
        self.assertNotIn("Previous conversation",main)
        self.assertIn("FLAG_SECURE",main)
        self.assertIn("PrivacyPolicy.photoDestination",main)
        model=(ROOT/"frontend/src/main/java/com/vijay/joyride/SpeechModelRecovery.java").read_text()
        self.assertIn("checkRecognitionSupport",model)
        self.assertIn("triggerModelDownload",model)
        self.assertNotIn("startListening(",model)
        manifest = (ROOT/"app/src/main/AndroidManifest.xml").read_text()
        self.assertNotIn("READ_MEDIA_IMAGES",manifest)

    def test_build_workflow(self):
        workflow = (ROOT/".github/workflows/build.yml").read_text()
        self.assertIn("assembleDebug", workflow)
        self.assertIn("apksigner", workflow)
        self.assertIn("upload-artifact", workflow)

if __name__ == "__main__":
    unittest.main()

