#!/usr/bin/env python3
"""
Bangun app/src/main/assets/wilayah/wilayah_indonesia.json dari data wilayah resmi (README.md, "Data wilayah").

Unduh dulu ke folder tersendiri (jangan di dalam repo):
  https://raw.githubusercontent.com/cahyadsn/wilayah/v2026.11/db/wilayah.sql
  https://raw.githubusercontent.com/cahyadsn/wilayah/v2026.11/db/wilayah_level_1_2.sql
lalu: python -I tools/buat_wilayah.py <folder_unduhan> app/src/main/assets/wilayah/wilayah_indonesia.json

Nama & kode dari wilayah.sql; titik pusat kab/kota (lat/lng, 4 desimal) dari wilayah_level_1_2.sql.
Skrip berhenti bila ada koordinat di luar Indonesia (kecuali yang dikoreksi di KOREKSI).
"""
import json
import re
import sys

src, keluar = sys.argv[1], sys.argv[2]
sys.stdout.reconfigure(encoding="utf-8")

nama = {}
for kode, n in re.findall(r"\('(\d{2}(?:\.\d{2})?)','((?:[^'\\]|\\.|'')*)'\)", open(f"{src}/wilayah.sql", encoding="utf-8").read()):
    nama[kode] = n.replace("''", "'").replace("\\'", "'").strip()

titik = {}
pola = re.compile(r"^\('(\d{2}\.\d{2})','((?:[^'\\]|\\.)*)','((?:[^'\\]|\\.)*)',\s*(-?[\d.]+),\s*(-?[\d.]+),")
for baris in open(f"{src}/wilayah_level_1_2.sql", encoding="utf-8"):
    m = pola.match(baris)
    if m:
        titik[m[1]] = (round(float(m[4]), 4), round(float(m[5]), 4))

# Koreksi salah ketik di sumber: Wakatobi (ibu kota Wangi-Wangi, sekitar 5,33 LS 123,54 BT) tertulis bujur 23,5389.
KOREKSI = {"74.07": (-5.3283, 123.5389)}
for k, v in KOREKSI.items():
    assert titik[k][1] < 90, "sumber sudah diperbaiki, hapus koreksi"
    titik[k] = v

prov = sorted(k for k in nama if len(k) == 2)
hasil, tanpa_titik = [], []
for p in prov:
    kab = []
    for k in sorted(k for k in nama if len(k) == 5 and k.startswith(p + ".")):
        t = titik.get(k)
        if t is None:
            tanpa_titik.append(k)
        kab.append({"kode": k, "nama": nama[k], "lat": t[0] if t else None, "lon": t[1] if t else None})
    hasil.append({"kode": p, "nama": nama[p], "kabkota": kab})

for p in hasil:
    for k in p["kabkota"]:
        if k["lat"] is not None:
            assert -11.5 <= k["lat"] <= 6.5 and 94.5 <= k["lon"] <= 141.5, k

doc = {
    "_catatan": "Data resmi kode dan nama wilayah Kemendagri: 38 provinsi dan seluruh kab/kota. "
                "lat/lon = titik pusat kab/kota (4 desimal) untuk jadwal sholat saat domisili dipilih manual (A3.3). "
                "Dibangun ulang dengan skrip, jangan disunting tangan. Sumber dan versi: README.md bagian Data wilayah.",
    "sumber": "Kepmendagri No 300.2.2-2138 Tahun 2025, via github.com/cahyadsn/wilayah rilis v2026.11 "
              "(db/wilayah.sql, titik pusat dari db/wilayah_level_1_2.sql)",
    "provinsi": hasil,
}
json.dump(doc, open(keluar, "w", encoding="utf-8", newline="\n"), ensure_ascii=False, indent=1)
print("provinsi", len(hasil), "kabkota", sum(len(p["kabkota"]) for p in hasil), "tanpa titik", tanpa_titik)
print([k["nama"] for p in hasil if p["kode"] == "31" for k in p["kabkota"]])
print([p["nama"] for p in hasil])
