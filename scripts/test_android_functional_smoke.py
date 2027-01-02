import importlib.util
import pathlib
import unittest
import xml.etree.ElementTree as ET

ROOT=pathlib.Path(__file__).resolve().parents[1]
spec=importlib.util.spec_from_file_location("functional", ROOT/".github/scripts/android-functional-smoke.py")
smoke=importlib.util.module_from_spec(spec)
spec.loader.exec_module(smoke)

class FunctionalSmokeHelpers(unittest.TestCase):
    def test_bounds_and_package(self):
        root=ET.fromstring("""<hierarchy>
            <node package="com.blacklotos0.pixelstarships" text="ИИ" bounds="[1,2][31,42]"/>
            <node package="other" text="ИИ" bounds="[1,2][31,42]"/>
            <node package="com.blacklotos0.pixelstarships" text="ИИ" bounds="[0,0][0,0]"/>
            </hierarchy>""")
        nodes=smoke.find(root,"ии")
        self.assertEqual(len(nodes),1)
        self.assertEqual(smoke.rect(nodes[0]),(1,2,31,42))
    def test_prefix_description_and_case(self):
        root=ET.fromstring("""<hierarchy>
            <node package="com.blacklotos0.pixelstarships" text="TOP 1 • 1,00" bounds="[2,2][3,3]"/>
            <node package="com.blacklotos0.pixelstarships" content-desc="Сценарий A: 1" bounds="[2,2][3,3]"/>
            </hierarchy>""")
        self.assertEqual(len(smoke.find(root,"top 1",prefix=True)),1)
        self.assertEqual(len(smoke.find(root,"Сценарий A: 1",description=True)),1)
        self.assertEqual(len(smoke.find(root,"top 1")),0)
    def test_malformed_bounds(self):
        for bounds in ("", "oops", "[0,0][0,0]", "[10,10][5,5]"):
            self.assertIsNone(smoke.rect(ET.Element("node",bounds=bounds)))
if __name__=="__main__": unittest.main()
