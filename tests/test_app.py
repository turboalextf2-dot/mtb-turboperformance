import unittest
from uuid import uuid4

from app import app


class AssetApiTests(unittest.TestCase):
    def setUp(self):
        self.client = app.test_client()
        self.suffix = uuid4().hex[:10].upper()
        self.asset = {
            "etiqueta": f"TP-TEST-{self.suffix}",
            "numero_serie": f"SERIAL-TEST-{self.suffix}",
            "nombre": "Monitor de pruebas",
            "tipo": "Monitor",
            "ubicacion": "QA",
            "estado": "Operativo",
        }
        response = self.client.post("/api/activos", json=self.asset)
        self.assertEqual(response.status_code, 201)
        self.asset_id = response.json["id"]

    def tearDown(self):
        self.client.delete(f"/api/activos/{self.asset_id}")

    def test_asset_crud_and_search(self):
        self.assertEqual(self.client.get("/").status_code, 200)
        self.assertEqual(self.client.get(f"/api/activos/{self.asset_id}").json["etiqueta"], self.asset["etiqueta"])
        result = self.client.get(f"/api/activos?q={self.asset['numero_serie']}")
        self.assertEqual(result.status_code, 200)
        self.assertEqual(result.json[0]["id"], self.asset_id)

        updated = self.client.put(
            f"/api/activos/{self.asset_id}",
            json={"ubicacion": "QA actualizada"},
        )
        self.assertEqual(updated.status_code, 200)
        self.assertEqual(updated.json["ubicacion"], "QA actualizada")

        deleted = self.client.delete(f"/api/activos/{self.asset_id}")
        self.assertEqual(deleted.status_code, 200)
        self.assertEqual(self.client.get(f"/api/activos/{self.asset_id}").status_code, 404)
        self.asset_id = -1

    def test_duplicate_serial_is_rejected(self):
        duplicate = {**self.asset, "etiqueta": f"TP-DUP-{self.suffix}"}
        response = self.client.post("/api/activos", json=duplicate)
        self.assertEqual(response.status_code, 409)

    def test_required_fields_are_validated(self):
        response = self.client.post("/api/activos", json={"etiqueta": ""})
        self.assertEqual(response.status_code, 400)


if __name__ == "__main__":
    unittest.main()
