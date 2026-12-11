#!/usr/bin/env python3
"""名刺の画像を Tesseract（日本語）で読み、アプリの文字認識（ML Kit）と同じ形の行（文字・位置・大きさ・文字のすき間）にする。

アプリの ML Kit は Android でしか動かないので、CardParser の検証にはこれで代用する（読み間違いの傾向は ML Kit と違う）。
使い方: python3 tess_lines.py IMG_DIR OUT_DIR
"""
import csv
import io
import json
import os
import subprocess
import sys


def ocr(path):
    tsv = subprocess.run(["tesseract"] + (["--tessdata-dir", os.environ["TESSDATA_DIR"]] if os.environ.get("TESSDATA_DIR") else []) + [path, "-", "-l", "jpn+eng", "--psm", "3", "tsv"],
                         capture_output=True, text=True).stdout
    rows = list(csv.DictReader(io.StringIO(tsv), delimiter="\t", quoting=csv.QUOTE_NONE))
    groups = {}
    for r in rows:
        if r["level"] != "5" or not r["text"].strip() or float(r["conf"]) < 5:
            continue
        key = (r["block_num"], r["par_num"], r["line_num"])
        groups.setdefault(key, []).append((int(r["left"]), int(r["top"]), int(r["width"]), int(r["height"]), r["text"].strip()))
    out = []
    for ws in groups.values():
        ws.sort()
        top = min(w[1] for w in ws); bottom = max(w[1] + w[3] for w in ws)
        left = ws[0][0]; right = max(w[0] + w[2] for w in ws)
        # 文字の高さ：言葉の高さの中央値（行の高さはかなと漢字で揺れるため）
        hs = sorted(w[3] for w in ws)
        h = max(1, hs[len(hs) // 2])
        text = ""; gaps = []; prev_right = None
        for (l, t, wd, wh, s) in ws:
            if prev_right is not None:
                g = (l - prev_right) / h
                # ML Kit と同じように、すき間が広いところ・英数字の言葉の間に空白を入れる
                if g > 0.45 or (s[0].isascii() and text and text[-1].isascii()):
                    text += " "
                gaps.append(round(g, 3))
            chars = [c for c in s if not c.isspace()]
            gaps.extend([0.05] * (len(chars) - 1))
            text += s
            prev_right = l + wd
        out.append({"text": text, "height": h, "top": top, "left": left, "width": right - left, "gaps": gaps})
    out.sort(key=lambda x: (x["top"], x["left"]))
    return out


def main():
    src, dst = sys.argv[1], sys.argv[2]
    os.makedirs(dst, exist_ok=True)
    for f in sorted(os.listdir(src)):
        if not f.lower().endswith((".png", ".jpg", ".jpeg")):
            continue
        lines = ocr(os.path.join(src, f))
        json.dump({"lines": lines}, open(os.path.join(dst, os.path.splitext(f)[0] + ".json"), "w"), ensure_ascii=False)


if __name__ == "__main__":
    main()
