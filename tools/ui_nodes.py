import re
import sys

xml = open('_ui.xml', encoding='utf-8').read()
pattern = re.compile(r'(?:text|content-desc)="([^"]+)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"')
seen = set()
for m in pattern.finditer(xml):
    t = m.group(1).strip()
    if not t:
        continue
    x1, y1, x2, y2 = map(int, m.groups()[1:])
    cx, cy = (x1 + x2) // 2, (y1 + y2) // 2
    key = (t, cx, cy)
    if key in seen:
        continue
    seen.add(key)
    if sys.argv[1:] :
        if not any(k in t for k in sys.argv[1:]):
            continue
    print(f'{t[:36]!r} center=({cx},{cy})')
