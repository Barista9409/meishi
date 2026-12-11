#!/usr/bin/env python3
"""見本の名刺画像を作る（読み取りの規則の検証用）。

いろいろな配置・文字の大きさ・ラベルの書き方で名刺を描き、次の3つを出力する。
  <out>/img/NNN.png      名刺の画像
  <out>/truth/NNN.json   正解（各項目）
  <out>/oracle/NNN.json  文字認識が完璧だった場合の行（文字・位置・大きさ）。CardParser だけを試すのに使う

人名・会社名はよくある姓名・言葉の組み合わせで作ったダミー。
使い方: python3 gen_cards.py OUT_DIR [枚数] [乱数の種]
"""
import json
import os
import random
import sys

from PIL import Image, ImageDraw, ImageFilter, ImageFont

FONTS = {
    "sans": "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc",
    "sans_bold": "/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc",
    "serif": "/usr/share/fonts/opentype/noto/NotoSerifCJK-Regular.ttc",
    "serif_bold": "/usr/share/fonts/opentype/noto/NotoSerifCJK-Bold.ttc",
}
JP_INDEX = 0  # ttc の中の Japanese は index 0

SURNAMES = [
    ("佐藤", "さとう"), ("鈴木", "すずき"), ("高橋", "たかはし"), ("田中", "たなか"), ("伊藤", "いとう"), ("渡辺", "わたなべ"),
    ("山本", "やまもと"), ("中村", "なかむら"), ("小林", "こばやし"), ("加藤", "かとう"), ("吉田", "よしだ"), ("山田", "やまだ"),
    ("佐々木", "ささき"), ("山口", "やまぐち"), ("松本", "まつもと"), ("井上", "いのうえ"), ("木村", "きむら"), ("林", "はやし"),
    ("斎藤", "さいとう"), ("清水", "しみず"), ("森", "もり"), ("池田", "いけだ"), ("橋本", "はしもと"), ("阿部", "あべ"),
    ("石川", "いしかわ"), ("前田", "まえだ"), ("長谷川", "はせがわ"), ("近藤", "こんどう"), ("青木", "あおき"), ("西村", "にしむら"),
    ("三浦", "みうら"), ("岡本", "おかもと"), ("中川", "なかがわ"), ("原", "はら"), ("宮本", "みやもと"), ("大野", "おおの"),
    ("神田", "かんだ"), ("服部", "はっとり"), ("見本", "みほん"), ("東海林", "しょうじ"),
]
GIVEN = [
    ("太郎", "たろう"), ("一郎", "いちろう"), ("健", "けん"), ("翔太", "しょうた"), ("大輔", "だいすけ"), ("誠", "まこと"),
    ("直樹", "なおき"), ("寛之", "ひろゆき"), ("花子", "はなこ"), ("美咲", "みさき"), ("陽子", "ようこ"), ("裕子", "ゆうこ"),
    ("恵", "めぐみ"), ("由美子", "ゆみこ"), ("拓也", "たくや"), ("健太郎", "けんたろう"), ("玲子", "れいこ"), ("翼", "つばさ"),
    ("浩二", "こうじ"), ("真由美", "まゆみ"), ("達也", "たつや"), ("優", "ゆう"), ("智子", "ともこ"), ("剛", "つよし"),
]
CO_WORDS = [("サンプル", "SAMPLE"), ("ミホン", "MIHON"), ("アオバ", "AOBA"), ("ヒカリ", "HIKARI"), ("ミライ", "MIRAI"),
            ("テクノ", "TECHNO"), ("ネクスト", "NEXT"), ("ソラ", "SORA"), ("カエデ", "KAEDE"), ("グリーン", "GREEN")]
CO_KANJI = ["東西", "北陸", "中央", "大和", "日本", "富士", "第一", "共栄", "三和", "旭"]
CO_TAIL = ["商事", "工業", "電機", "システム", "ソリューションズ", "建設", "製作所", "物産", "技研", "ジャパン", "テクノロジーズ", "精機"]
DEPTS = [
    "営業本部 第一営業部", "経営企画室", "開発部 第二開発課", "総務部", "人事部 人材開発課", "技術本部 品質保証部",
    "法人営業部 法人営業課", "DX推進室", "マーケティング部", "製造部 生産管理課", "情報システム部", "海外事業部 アジア課",
    "デジタルサービス営業本部", "研究開発センター", "カスタマーサポートグループ",
]
TITLES = ["部長", "課長", "主任", "係長", "マネージャー", "代表取締役社長", "取締役", "リーダー", "執行役員", "室長", "担当課長", "次長", ""]
BRANCHES = ["東京支社", "大阪支店", "名古屋営業所", "北陸支社", "九州支店"]
PREFS = [("東京都", ["千代田区丸の内", "港区芝浦", "新宿区西新宿", "中央区日本橋"]), ("大阪府", ["大阪市北区梅田", "大阪市中央区本町"]),
         ("石川県", ["金沢市広岡", "白山市見本町"]), ("愛知県", ["名古屋市中区栄", "名古屋市西区見本"]), ("福岡県", ["福岡市博多区博多駅前"]),
         ("北海道", ["札幌市中央区北一条西"]), ("神奈川県", ["横浜市西区みなとみらい"])]
BUILDINGS = ["見本ビル5F", "サンプルタワー12階", "第二見本ビル 3F", "ミホンプラザ8階", ""]
FOOTNOTES = ["森林認証紙", "この名刺は再生紙を使用しています", "※弊社よりメール等でお役立ち情報をご提供させて頂く場合がございます。", ""]

ROMA = {
    "あ": "a", "い": "i", "う": "u", "え": "e", "お": "o", "か": "ka", "き": "ki", "く": "ku", "け": "ke", "こ": "ko",
    "さ": "sa", "し": "shi", "す": "su", "せ": "se", "そ": "so", "た": "ta", "ち": "chi", "つ": "tsu", "て": "te", "と": "to",
    "な": "na", "に": "ni", "ぬ": "nu", "ね": "ne", "の": "no", "は": "ha", "ひ": "hi", "ふ": "fu", "へ": "he", "ほ": "ho",
    "ま": "ma", "み": "mi", "む": "mu", "め": "me", "も": "mo", "や": "ya", "ゆ": "yu", "よ": "yo", "ら": "ra", "り": "ri",
    "る": "ru", "れ": "re", "ろ": "ro", "わ": "wa", "を": "wo", "ん": "n", "が": "ga", "ぎ": "gi", "ぐ": "gu", "げ": "ge",
    "ご": "go", "ざ": "za", "じ": "ji", "ず": "zu", "ぜ": "ze", "ぞ": "zo", "だ": "da", "で": "de", "ど": "do", "ば": "ba",
    "び": "bi", "ぶ": "bu", "べ": "be", "ぼ": "bo", "ぱ": "pa", "ぴ": "pi", "ぷ": "pu", "ぺ": "pe", "ぽ": "po",
}


def romaji(kana):
    out = ""
    i = 0
    while i < len(kana):
        c = kana[i]
        if c == "っ" and i + 1 < len(kana):
            out += ROMA.get(kana[i + 1], "")[:1]
        elif c in "ゃゅょ" and out:
            v = {"ゃ": "a", "ゅ": "u", "ょ": "o"}[c]
            out = out[:-1] + v if out.endswith(("shi", "chi", "ji")) else out[:-1] + "y" + v
        else:
            out += ROMA.get(c, "")
        i += 1
    return out.replace("ou", "o").replace("uu", "u")


def font(kind, size):
    return ImageFont.truetype(FONTS[kind], size, index=JP_INDEX)


class Card:
    def __init__(self, w=1820, h=1100):
        self.img = Image.new("RGB", (w, h), (252, 252, 250))
        self.d = ImageDraw.Draw(self.img)
        self.lines = []  # 文字認識が完璧だった場合の行

    def text(self, xy, s, f, fill=(30, 30, 30), spacing=0, record=True, as_text=None):
        """文字を描く。spacing は文字間（px）。描いた行の位置・すき間を記録する。カードからはみ出すなら文字を小さくする"""
        x, y = xy
        W = self.img.size[0]
        while f.size > 14 and x + self.d.textlength(s, font=f) + spacing * len(s) > W - 40:
            f = ImageFont.truetype(f.path, f.size - 2, index=JP_INDEX)
        boxes = []
        for ch in s:
            if ch == " " and spacing == 0:
                x += f.size * 0.35
                continue
            if ch == " ":
                x += spacing
                continue
            bb = self.d.textbbox((x, y), ch, font=f)
            self.d.text((x, y), ch, font=f, fill=fill)
            boxes.append(bb)
            x = bb[2] + spacing + (1 if spacing else 0)
        if record and boxes:
            top = min(b[1] for b in boxes); bottom = max(b[3] for b in boxes)
            left = boxes[0][0]; right = boxes[-1][2]
            h = max(1, bottom - top)
            gaps = [round((b[0] - a[2]) / h, 3) for a, b in zip(boxes, boxes[1:])]
            self.lines.append({"text": as_text or s, "height": h, "top": top, "left": left, "width": right - left, "gaps": gaps})
        return x


def make(i, rnd):
    sur, sur_k = rnd.choice(SURNAMES)
    giv, giv_k = rnd.choice(GIVEN)
    word, logo = rnd.choice(CO_WORDS)
    if rnd.random() < 0.5:
        co_core = word + rnd.choice(CO_TAIL)
    else:
        co_core = rnd.choice(CO_KANJI) + rnd.choice(CO_TAIL)
    company = rnd.choice(["株式会社" + co_core, co_core + "株式会社", co_core + "株式会社", "有限会社" + co_core])
    branch = rnd.choice(BRANCHES) if rnd.random() < 0.25 else ""
    dept = rnd.choice(DEPTS)
    title = rnd.choice(TITLES)
    pref, towns = rnd.choice(PREFS)
    address = f"{pref}{rnd.choice(towns)}{rnd.randint(1, 5)}丁目{rnd.randint(1, 30)}-{rnd.randint(1, 30)}"
    building = rnd.choice(BUILDINGS)
    postal = f"{rnd.randint(100, 998)}-{rnd.randint(0, 9999):04d}"
    area = rnd.choice(["03", "06", "076", "052", "092", "011", "045"])
    def num(a):
        rest = 10 - len(a)
        mid = rest - 4
        return f"{a}-{rnd.randint(10 ** (mid - 1), 10 ** mid - 1)}-{rnd.randint(0, 9999):04d}"
    phone = num(area)
    fax = num(area) if rnd.random() < 0.6 else ""
    mobile = f"0{rnd.choice('789')}0-{rnd.randint(1000, 9999)}-{rnd.randint(0, 9999):04d}" if rnd.random() < 0.5 else ""
    domain = logo.lower() + rnd.choice([".co.jp", ".com", ".jp"])
    local = rnd.choice([f"{romaji(giv_k)}.{romaji(sur_k)}", f"{romaji(sur_k)}", f"{romaji(giv_k)}_{romaji(sur_k)}", f"{romaji(sur_k)}-{romaji(giv_k)[0]}"])
    email = f"{local}@{domain}"
    url = rnd.choice([f"https://www.{domain}/", f"www.{domain}", f"https://{domain}"])
    footnote = rnd.choice(FOOTNOTES) if rnd.random() < 0.5 else ""

    c = Card()
    W, H = c.img.size
    serif = rnd.random() < 0.4
    nf = font("serif" if serif else "sans", rnd.randint(78, 110))
    small = rnd.randint(30, 38)
    f_small = font("sans", small)
    f_kana = font("sans", rnd.randint(24, 30))
    f_co = font("sans_bold", rnd.randint(40, 52))

    layout = rnd.choice(["center", "left", "right_block", "company_top", "title_inline"])
    name_style = rnd.choice(["plain", "space", "wide", "letter"])
    name_text = {"plain": sur + giv, "space": sur + " " + giv, "wide": sur + " " + giv, "letter": sur + giv}[name_style]
    letter_sp = int(nf.size * 0.45) if name_style == "letter" else 0

    # ロゴ（英字）
    logo_y = rnd.randint(70, 140)
    has_logo = rnd.random() < 0.6
    if has_logo:
        lf = font("sans_bold", rnd.randint(70, 100))
        c.text((90, logo_y), logo, lf, fill=(180, 30, 40))

    # 名前
    if layout == "center":
        nx = int(W * rnd.uniform(0.33, 0.42)); ny = int(H * rnd.uniform(0.25, 0.36))
    elif layout == "left":
        nx = 90; ny = int(H * rnd.uniform(0.38, 0.48))
        if name_style == "letter":
            nf = font("serif" if serif else "sans", 72)
    elif layout == "company_top":
        nx = int(W * rnd.uniform(0.08, 0.3)); ny = int(H * 0.42)
    elif layout == "title_inline":
        nx = int(W * rnd.uniform(0.3, 0.4)); ny = int(H * 0.38)
    else:
        nx = int(W * 0.45); ny = int(H * 0.18)
    if layout == "company_top":
        c.text((int(W * rnd.uniform(0.08, 0.3)), int(H * 0.08) + (110 if has_logo else 0)), company + (" " + branch if branch else ""), f_co)
    kana_above = rnd.random() < 0.55
    truth_kana = ""
    # 名前の前の部署・役職（右の塊の配置では名前の下）
    if kana_above:
        truth_kana = f"{sur_k} {giv_k}"
        if name_style in ("wide", "letter") and rnd.random() < 0.7:
            # ふりがなを姓・名の上に分けて置く
            c.text((nx, ny - f_kana.size - 18), sur_k, f_kana)
            c.text((nx + int(nf.size * (len(sur) + 0.6 + len(sur) * 0.45 * (name_style == "letter")) * 1.0), ny - f_kana.size - 18), giv_k, f_kana)
        else:
            c.text((nx, ny - f_kana.size - 18), truth_kana, f_kana)
    inline_title = layout == "title_inline" and title and name_style in ("plain", "space")
    if inline_title:
        # 「部長　見本 太郎」のように役職が名前の前にある（文字認識では1行になる）
        tf = font("sans", int(nf.size * 0.45))
        x = c.text((nx, ny + int(nf.size * 0.45)), title, tf, record=False)
        c.text((x + 30, ny), name_text, nf, record=False)
        c.lines.append({"text": f"{title} {name_text}", "height": nf.size, "top": ny, "left": nx, "width": int(nf.size * (len(name_text) + 2)), "gaps": []})
    elif name_style == "wide":
        x = c.text((nx, ny), sur, nf)
        c.text((x + nf.size * 0.9, ny), giv, nf)
    else:
        # 1文字ずつ離した名前は、文字認識が空白を入れる場合と入れない場合がある
        c.text((nx, ny), name_text, nf, spacing=letter_sp, as_text=" ".join(name_text) if letter_sp and rnd.random() < 0.5 else None)
    y = ny + nf.size + 40
    roman = rnd.random() < 0.3
    if roman:
        c.text((nx, y), f"{romaji(giv_k).capitalize()} {romaji(sur_k).capitalize()}", font("sans", 30)); y += 50

    blk_x = nx if layout != "left" else int(W * 0.55)
    by = y + 10 if layout != "left" else int(H * 0.15)
    if layout == "left":
        # 左に名前、右に会社・部署・連絡先
        pass
    titles_lines = []
    if title and rnd.random() < 0.2 and "課" in dept:
        # 兼務の書き方
        titles_lines = [dept.split(" ")[-1] + "長 兼", "企画課 担当課長"]
        truth_title = "課長 担当課長"
        truth_dept = dept.split(" ")[0] if " " in dept else ""
        truth_dept = (truth_dept + " " if truth_dept else "") + dept.split(" ")[-1] + " 兼 企画課"
        if " " not in dept:
            truth_dept = dept + " 兼 企画課"
        for t in [dept.split(" ")[0]] if " " in dept else []:
            c.text((blk_x, by), t, f_small); by += small + 16
        for t in titles_lines:
            c.text((blk_x, by), t, f_small); by += small + 16
    else:
        truth_title = title
        truth_dept = dept
        if inline_title:
            c.text((blk_x, by), dept, f_small); by += small + 16
        elif title and rnd.random() < 0.5:
            c.text((blk_x, by), f"{dept}　{title}", f_small); by += small + 16
        else:
            c.text((blk_x, by), dept, f_small); by += small + 16
            if title:
                c.text((blk_x, by), title, f_small); by += small + 16
    if branch:
        truth_dept = branch + " " + truth_dept
    by += 20
    co_text = company + (" " + branch if branch else "")
    if layout != "company_top":
        c.text((blk_x, by), co_text, f_co); by += f_co.size + 24

    lab = rnd.choice([("TEL", "FAX", "携帯", "E-mail"), ("Tel:", "Fax:", "Mobile:", "Mail:"), ("T.", "F.", "M.", "E."), ("電話", "FAX", "携帯", "メール")])
    if rnd.random() < 0.5:
        c.text((blk_x, by), f"〒{postal} {address}" + (f" {building}" if building else ""), f_small); by += small + 14
    else:
        c.text((blk_x, by), f"〒{postal}", f_small); by += small + 12
        c.text((blk_x, by), address, f_small); by += small + 12
        if building:
            c.text((blk_x, by), building, f_small); by += small + 12
    if fax and rnd.random() < 0.6:
        c.text((blk_x, by), f"{lab[0]} {phone}　{lab[1]} {fax}", f_small); by += small + 12
    else:
        c.text((blk_x, by), f"{lab[0]} {phone}", f_small); by += small + 12
        if fax:
            c.text((blk_x, by), f"{lab[1]} {fax}", f_small); by += small + 12
    if mobile:
        c.text((blk_x, by), f"{lab[2]} {mobile}", f_small); by += small + 12
    c.text((blk_x, by), f"{lab[3]} {email}", f_small); by += small + 12
    c.text((blk_x, by), url, f_small); by += small + 12
    if footnote:
        c.text((80 if len(footnote) < 10 else 300, H - 70), footnote, font("sans", 22))

    truth = {
        "name": f"{sur} {giv}", "nameKana": truth_kana, "company": company, "department": truth_dept, "title": truth_title,
        "postalCode": postal, "address": address + (f" {building}" if building else ""), "phone": phone, "mobile": mobile,
        "fax": fax, "email": email, "url": url,
    }
    return c, truth


def main():
    out = sys.argv[1]
    n = int(sys.argv[2]) if len(sys.argv) > 2 else 100
    rnd = random.Random(int(sys.argv[3]) if len(sys.argv) > 3 else 1)
    for sub in ("img", "truth", "oracle"):
        os.makedirs(os.path.join(out, sub), exist_ok=True)
    for i in range(n):
        c, truth = make(i, rnd)
        img = c.img
        # 写真らしさ：少しぼかし・縮小
        if rnd.random() < 0.5:
            img = img.filter(ImageFilter.GaussianBlur(rnd.uniform(0.3, 1.0)))
        img.save(os.path.join(out, "img", f"{i:03d}.png"))
        json.dump(truth, open(os.path.join(out, "truth", f"{i:03d}.json"), "w"), ensure_ascii=False, indent=1)
        json.dump({"lines": c.lines}, open(os.path.join(out, "oracle", f"{i:03d}.json"), "w"), ensure_ascii=False)


if __name__ == "__main__":
    main()
