"""Offline checks for verify-release.py. Real signing is checked by apksigner on the supplied file."""
from pathlib import Path
from tempfile import TemporaryDirectory
import runpy
import unittest
from unittest.mock import patch
import zipfile

tool = runpy.run_path(str(Path(__file__).with_name("verify-release.py")))
cert = "Number of signers: 1\nSigner #1 certificate SHA-256 digest: " + tool["PROJECT_CERT"] + "\n"
package = "package: name='me.yun.usagipass' versionCode='18' versionName='0.9.0'\n"


class ReleaseTest(unittest.TestCase):
    def test_single_project_cert(self):
        tool["check_certificate"](cert)
        for invalid in ("", cert.replace(tool["PROJECT_CERT"], "0" * 64),
                        cert + cert.replace("#1", "#2")):
            with self.assertRaises(ValueError):
                tool["check_certificate"](invalid)

    def test_scheme_label_from_build_tools_37(self):
        output = cert.replace("Signer #1", "V3.0 Signer:")
        tool["check_certificate"](output + "V3.0 Signer: public key SHA-256 digest: ignored\n")
        tool["check_certificate"](output.replace("V3.0", "V3.1"))
        for bad in (output.replace("signers: 1", "signers: 2"), output.split("\n", 1)[1],
                    output.replace("V3.0 Signer:", "Other:"), output + cert.split("\n", 1)[1],
                    output.replace(tool["PROJECT_CERT"], "f" * 64)):
            with self.assertRaises(ValueError):
                tool["check_certificate"](bad)

    def test_only_expected_release(self):
        tool["check_badging"](package)
        for invalid in ("", package + "application-debuggable\n", package.replace("18", "17"),
                        package.replace("usagipass", "usagipass.debug"), package + "application-debuggable"):
            with self.assertRaises(ValueError):
                tool["check_badging"](invalid)

    def test_payload_integrity(self):
        with TemporaryDirectory() as tmp:
            base = Path(tmp) / "unsigned.apk"
            signed = Path(tmp) / "signed.apk"
            for apk in (base, signed):
                with zipfile.ZipFile(apk, "w") as z:
                    for name in ("java_init.list", "module.prop", "scope.list"):
                        z.writestr("META-INF/xposed/" + name, b"test")
                    if apk == signed:
                        z.writestr("META-INF/CERT.SF", b"fixture")
            self.assertEqual(tool["payload"](base), tool["payload"](signed))
            with zipfile.ZipFile(signed, "a") as z:
                z.writestr("extra", b"changed")
            verify = tool["verify"]
            with patch.dict(verify.__globals__, run=lambda *a: cert if a[0] == "apksigner" else package):
                with self.assertRaisesRegex(ValueError, "differs"):
                    verify(base, signed)
                with self.assertRaisesRegex(ValueError, "separate"):
                    verify(base, base)


if __name__ == "__main__":
    unittest.main()
