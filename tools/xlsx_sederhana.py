"""
Penulis .xlsx kecil tanpa pustaka luar (hanya zipfile), meniru tampilan Contoh_Dataset_Aha_2_Responden.xlsx:
setiap lembar = satu Excel Table (TableStyleLight1, filter), semua sel bergaris tipis, judul kolom tebal
abu-abu, baris & kolom pertama dibekukan, angka pecahan 0.000. Lembar teks (mis. Keterangan) tanpa tabel.
"""
import re
import zipfile
from xml.sax.saxutils import escape

_S_JUDUL, _S_TEKS, _S_BULAT, _S_PECAHAN, _S_JUDUL_LEPAS, _S_TEKS_LEPAS = 1, 2, 3, 4, 5, 6

_STYLES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
<numFmts count="1"><numFmt numFmtId="164" formatCode="0.000"/></numFmts>
<fonts count="3"><font><sz val="11"/><name val="Calibri"/><family val="2"/></font>
<font><b/><sz val="10"/><name val="Arial"/></font><font><sz val="10"/><name val="Arial"/></font></fonts>
<fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill>
<fill><patternFill patternType="solid"><fgColor rgb="FFD9D9D9"/><bgColor indexed="64"/></patternFill></fill></fills>
<borders count="2"><border><left/><right/><top/><bottom/><diagonal/></border>
<border><left style="thin"><color rgb="FF000000"/></left><right style="thin"><color rgb="FF000000"/></right>
<top style="thin"><color rgb="FF000000"/></top><bottom style="thin"><color rgb="FF000000"/></bottom><diagonal/></border></borders>
<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
<cellXfs count="7">
<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
<xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>
<xf numFmtId="0" fontId="2" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment vertical="top"/></xf>
<xf numFmtId="1" fontId="2" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment vertical="top"/></xf>
<xf numFmtId="164" fontId="2" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment vertical="top"/></xf>
<xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/>
<xf numFmtId="0" fontId="2" fillId="0" borderId="0" xfId="0" applyFont="1"/>
</cellXfs>
<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>
</styleSheet>"""

_NS = 'xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"'
_NS_R = 'xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"'
# Karakter kontrol tidak sah di XML 1.0.
_TAK_SAH = re.compile("[\x00-\x08\x0b\x0c\x0e-\x1f]")


def huruf_kolom(i):
    """0 -> A, 25 -> Z, 26 -> AA."""
    s = ""
    i += 1
    while i:
        i, r = divmod(i - 1, 26)
        s = chr(65 + r) + s
    return s


def _teks(t):
    return escape(_TAK_SAH.sub("", str(t)))


def _sel(ref, v, gaya_teks=_S_TEKS):
    if v is None or v == "":
        return f'<c r="{ref}" s="{gaya_teks}"/>'
    if isinstance(v, bool):
        v = "ya" if v else "tidak"
    if isinstance(v, int):
        return f'<c r="{ref}" s="{_S_BULAT}"><v>{v}</v></c>'
    if isinstance(v, float):
        return f'<c r="{ref}" s="{_S_PECAHAN}"><v>{repr(v)}</v></c>'
    return f'<c r="{ref}" s="{gaya_teks}" t="inlineStr"><is><t xml:space="preserve">{_teks(v)}</t></is></c>'


def _lebar(kolom, baris):
    hasil = []
    for j, k in enumerate(kolom):
        panjang = max([len(str(k))] + [len(str(b[j])) for b in baris[:500] if j < len(b) and b[j] is not None])
        hasil.append(min(max(panjang + 2, 7), 60))
    return hasil


def _lembar_tabel(kolom, baris, id_tabel):
    n_baris = max(len(baris), 1)  # Tabel Excel butuh minimal satu baris data.
    akhir = f"{huruf_kolom(len(kolom) - 1)}{n_baris + 1}"
    cols = "".join(f'<col min="{j + 1}" max="{j + 1}" width="{w}" customWidth="1"/>'
                   for j, w in enumerate(_lebar(kolom, baris)))
    isi = ['<row r="1" ht="32" customHeight="1">' +
           "".join(_sel(f"{huruf_kolom(j)}1", k, _S_JUDUL) for j, k in enumerate(kolom)) + "</row>"]
    for i, b in enumerate(baris or [[None] * len(kolom)], start=2):
        isi.append(f'<row r="{i}">' + "".join(_sel(f"{huruf_kolom(j)}{i}", b[j] if j < len(b) else None)
                                               for j in range(len(kolom))) + "</row>")
    return (f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet {_NS} {_NS_R}>'
            f'<dimension ref="A1:{akhir}"/><sheetViews><sheetView workbookViewId="0">'
            '<pane xSplit="1" ySplit="1" topLeftCell="B2" activePane="bottomRight" state="frozen"/>'
            '<selection pane="bottomRight" activeCell="B2" sqref="B2"/></sheetView></sheetViews>'
            f'<sheetFormatPr defaultRowHeight="15"/><cols>{cols}</cols><sheetData>{"".join(isi)}</sheetData>'
            '<pageMargins left="0.75" right="0.75" top="1" bottom="1" header="0.5" footer="0.5"/>'
            '<tableParts count="1"><tablePart r:id="rId1"/></tableParts></worksheet>'), akhir


def _tabel(id_tabel, nama, kolom, akhir):
    cols = "".join(f'<tableColumn id="{j + 1}" name="{_teks(k)}"/>' for j, k in enumerate(kolom))
    return (f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><table {_NS} id="{id_tabel}" '
            f'name="{nama}" displayName="{nama}" ref="A1:{akhir}" headerRowCount="1">'
            f'<autoFilter ref="A1:{akhir}"/><tableColumns count="{len(kolom)}">{cols}</tableColumns>'
            '<tableStyleInfo name="TableStyleLight1" showFirstColumn="0" showLastColumn="0" showRowStripes="1" '
            'showColumnStripes="0"/></table>')


def _lembar_teks(baris):
    isi = "".join(f'<row r="{i}">{_sel(f"A{i}", t, _S_JUDUL_LEPAS if i == 1 else _S_TEKS_LEPAS)}</row>'
                  for i, t in enumerate(baris, start=1))
    return (f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet {_NS}>'
            '<sheetFormatPr defaultRowHeight="15"/><cols><col min="1" max="1" width="120" customWidth="1"/></cols>'
            f'<sheetData>{isi}</sheetData></worksheet>')


def tulis_xlsx(path, lembar):
    """
    lembar: daftar (nama_lembar, kolom, baris) untuk tabel, atau (nama_lembar, None, [teks, ...]) untuk
    lembar teks. Nama lembar dipakai juga (tanpa garis bawah) sebagai nama tabel.
    """
    nama_ada = [n for n, _, _ in lembar]
    if len(set(nama_ada)) != len(nama_ada):
        raise ValueError("nama lembar ganda")
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
        ct = ['<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
              '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
              '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
              '<Default Extension="xml" ContentType="application/xml"/>'
              '<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>'
              '<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>']
        sheets, rels = [], []
        id_tabel = 0
        for i, (nama, kolom, baris) in enumerate(lembar, start=1):
            ct.append(f'<Override PartName="/xl/worksheets/sheet{i}.xml" '
                      'ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>')
            sheets.append(f'<sheet name="{_teks(nama)}" sheetId="{i}" r:id="rId{i}"/>')
            rels.append(f'<Relationship Id="rId{i}" Type="http://schemas.openxmlformats.org/officeDocument/2006/'
                        f'relationships/worksheet" Target="worksheets/sheet{i}.xml"/>')
            if kolom is None:
                z.writestr(f"xl/worksheets/sheet{i}.xml", _lembar_teks(baris))
                continue
            if len(set(kolom)) != len(kolom):
                raise ValueError(f"kolom ganda di lembar {nama}")
            id_tabel += 1
            xml, akhir = _lembar_tabel(kolom, baris, id_tabel)
            z.writestr(f"xl/worksheets/sheet{i}.xml", xml)
            z.writestr(f"xl/worksheets/_rels/sheet{i}.xml.rels",
                       '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
                       '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
                       '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/'
                       f'relationships/table" Target="../tables/table{id_tabel}.xml"/></Relationships>')
            z.writestr(f"xl/tables/table{id_tabel}.xml", _tabel(id_tabel, re.sub(r"\W", "", nama), kolom, akhir))
            ct.append(f'<Override PartName="/xl/tables/table{id_tabel}.xml" '
                      'ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.table+xml"/>')
        ct.append("</Types>")
        z.writestr("[Content_Types].xml", "".join(ct))
        z.writestr("_rels/.rels", '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
                   '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
                   '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/'
                   'relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>')
        n = len(lembar)
        z.writestr("xl/workbook.xml", f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook {_NS} {_NS_R}>'
                   f'<sheets>{"".join(sheets)}</sheets></workbook>')
        z.writestr("xl/_rels/workbook.xml.rels",
                   '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
                   '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
                   + "".join(rels) +
                   f'<Relationship Id="rId{n + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/'
                   'relationships/styles" Target="styles.xml"/></Relationships>')
        z.writestr("xl/styles.xml", _STYLES)
