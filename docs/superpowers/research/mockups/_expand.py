import re, os, glob, sys
sprite = open(r"E:\paperX\docs\superpowers\research\mockups\_sprite.svg", encoding="utf-8").read()
sym_re = re.compile(r'<symbol id="(i-[a-z]+)"[^>]*>(.*?)</symbol>', re.DOTALL)
symbols = {m.group(1): m.group(2) for m in sym_re.finditer(sprite)}

def expand(m):
    sid = m.group(1)
    body = symbols.get(sid, '')
    return f'<svg width="1em" height="1em" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round" style="display:inline-block;vertical-align:-0.15em">{body}</svg>'

for f in sorted(glob.glob(r"E:\paperX\docs\superpowers\research\mockups\0*.html")):
    c = open(f, encoding="utf-8").read()
    new = re.sub(r'<use href="#(i-[a-z]+)"\s*/?>', expand, c)
    if new != c:
        open(f, "w", encoding="utf-8").write(new)
        print(f"expanded {os.path.basename(f)}")
