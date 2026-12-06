# -*- coding: utf-8 -*-
"""把生成的 docx 转成可打印 HTML（保留段落、表格、图片与字体样式）。"""
from __future__ import annotations

import base64
import html
import re
from pathlib import Path

import docx
from docx.oxml.ns import qn
from docx.table import Table
from docx.text.paragraph import Paragraph

ROOT = Path(r"D:\deepseek harness workspace\AI_Request_check")
DOCX = next((ROOT / "experiments" / "exp9").glob("*.docx"))
OUT = ROOT / "experiments" / "exp9" / "report.html"


def iter_blocks(document):
    for child in document.element.body.iterchildren():
        if child.tag == qn("w:p"):
            yield Paragraph(child, document)
        elif child.tag == qn("w:tbl"):
            yield Table(child, document)


def image_html(paragraph):
    blips = paragraph._p.findall(".//" + qn("a:blip"))
    out = []
    for blip in blips:
        rid = blip.get(qn("r:embed"))
        if not rid:
            continue
        part = paragraph.part.related_parts.get(rid)
        if part is None:
            continue
        mime = getattr(part, "content_type", "image/png")
        data = base64.b64encode(part.blob).decode("ascii")
        out.append(f'<img src="data:{mime};base64,{data}" />')
    return "".join(out)


def table_html(table):
    widths = []
    for col in table.columns:
        try:
            widths.append(col.width.cm if col.width else None)
        except Exception:
            widths.append(None)
    if not all(widths) or not widths:
        widths = [17.4 / len(table.columns)] * len(table.columns)
    total = sum(widths) or 1
    cols = "".join(f'<col style="width:{w / total * 100:.2f}%">' for w in widths)
    rows = []
    for i, row in enumerate(table.rows):
        cells = []
        for cell in row.cells:
            text = "<br>".join(html.escape(p.text) for p in cell.paragraphs).strip()
            cells.append(f"<td>{text}</td>")
        tag = "th" if i == 0 else "td"
        if i == 0:
            cells = [c.replace("<td>", "<th>").replace("</td>", "</th>") for c in cells]
            rows.append("<thead><tr>" + "".join(cells) + "</tr></thead>")
        else:
            rows.append("<tr>" + "".join(cells) + "</tr>")
    return f'<table><colgroup>{cols}</colgroup>{"".join(rows)}</table>'


def main():
    d = docx.Document(str(DOCX))
    parts = []
    in_ul = False
    in_code = False
    for block in iter_blocks(d):
        if isinstance(block, Table):
            if in_ul:
                parts.append("</ul>"); in_ul = False
            if in_code:
                parts.append("</pre>"); in_code = False
            parts.append(table_html(block))
            continue
        p = block
        text = p.text.strip()
        style = p.style.name if p.style else "Normal"
        if not text and not image_html(p):
            continue
        if image_html(p):
            if in_ul:
                parts.append("</ul>"); in_ul = False
            if in_code:
                parts.append("</pre>"); in_code = False
            parts.append(image_html(p))
            continue
        if style == "Title":
            parts.append(f'<h1 class="title">{html.escape(text)}</h1>')
            continue
        if style.startswith("Heading"):
            level = style.replace("Heading ", "")
            if in_ul:
                parts.append("</ul>"); in_ul = False
            if in_code:
                parts.append("</pre>"); in_code = False
            cls = ' class="pagebreak"' if text.startswith("4.") else ""
            parts.append(f"<h{level}{cls}>{html.escape(text)}</h{level}>")
            continue
        if style == "List Bullet":
            if in_code:
                parts.append("</pre>"); in_code = False
            if not in_ul:
                parts.append("<ul>"); in_ul = True
            parts.append(f"<li>{html.escape(text)}</li>")
            continue
        if in_ul:
            parts.append("</ul>"); in_ul = False
        is_code = any((r.font.name or "") == "Consolas" for r in p.runs if r.text.strip())
        if is_code:
            if not in_code:
                parts.append("<pre class=\"code\">"); in_code = True
            parts.append(html.escape(p.text) + "\n")
            continue
        if in_code:
            parts.append("</pre>"); in_code = False
        if re.match(r"^(图|表|代码|日志)3-\d+", text):
            cls = "figcap" if text.startswith("图") else "caption"
            parts.append(f'<div class="{cls}">{html.escape(text)}</div>')
        else:
            parts.append(f"<p>{html.escape(text)}</p>")
    if in_ul:
        parts.append("</ul>")
    if in_code:
        parts.append("</pre>")
    css = """
@page { size: 8.5in 11in; }
body { font-family: "Microsoft YaHei", "SimSun", sans-serif; font-size: 10.5pt; line-height: 1.22; color: #000; margin: 0; }
h1.title { font-size: 20pt; text-align: center; margin: 0 0 15pt; font-weight: bold; }
h2 { font-size: 12.5pt; margin: 9pt 0 6pt; font-weight: bold; page-break-after: avoid; }
h3 { font-size: 11pt; margin: 9pt 0 6pt; font-weight: bold; page-break-after: avoid; }
p { margin: 0 0 6pt; text-align: justify; }
ul { margin: 2pt 0 6pt 18pt; padding: 0; }
li { margin: 0 0 3pt; line-height: 1.2; }
table { width: 100%; border-collapse: collapse; table-layout: fixed; margin: 4pt 0 8pt; font-size: 8.2pt; }
th, td { border: 1px solid #000; padding: 3pt; vertical-align: top; word-wrap: break-word; }
th { background: #E8EEF7; text-align: center; font-weight: bold; }
thead { display: table-header-group; }
tr { page-break-inside: avoid; }
.caption { font-size: 9pt; text-align: center; font-weight: bold; color: #333; margin: 6pt 0 2pt; page-break-after: avoid; }
.figcap { font-size: 9pt; text-align: center; color: #555; margin: 2pt 0 8pt; }
img { display: block; margin: 6pt auto 2pt; max-width: 100%; }
pre.code { font-family: Consolas, "SimSun", monospace; font-size: 8.5pt; background: #F2F3F5; white-space: pre-wrap; padding: 2pt 6pt; margin: 0 0 6pt; line-height: 1.1; }
.pagebreak { page-break-before: always; }
"""
    html_doc = f"<!doctype html><html><head><meta charset='utf-8'><style>{css}</style></head><body>{''.join(parts)}</body></html>"
    OUT.write_text(html_doc, encoding="utf-8")
    print(OUT, len(html_doc))


if __name__ == "__main__":
    main()
