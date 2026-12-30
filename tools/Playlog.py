"""Check the player-facing history, optionally build its offline index. Python 3.9+."""
import argparse
from html import escape
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
BOOK = ROOT / 'docs' / 'playable-versions.md'
VERSION = re.compile(r'0\.\d+\.\d+(?:-(?:alpha\.\d+(?:\.\d+)?|[a-z0-9-]+))?')


def releases(source):
    rows = []
    seen = set()
    for line in source.splitlines():
        if not line.startswith('| 0.'):
            continue
        fields = [f.strip() for f in line.split('|')]
        if len(fields) != 5 or fields[0] or fields[4] or not all(fields[1:4]):
            raise ValueError('Incomplete version row ' + line)
        v, change, where = fields[1:4]
        if not VERSION.fullmatch(v) or v in seen:
            raise ValueError('Missing or duplicate version ' + v)
        if '-alpha.' in v:
            key = tuple(map(int, v.split('-alpha.')[1].split('.')))
            if rows and '-alpha.' in rows[-1][0] and key <= tuple(map(int, rows[-1][0].split('-alpha.')[1].split('.'))):
                raise ValueError('Append new versions after older versions')
        seen.add(v)
        rows.append((v, change, where))
    if not rows:
        raise ValueError('Empty release log')
    return rows


def check(version, rows, catalog=None):
    if rows[-1][0] != version:
        raise ValueError('Append a player-facing entry for ' + version)
    if catalog is None:
        return
    versions = {r[0] for r in rows}
    for d in catalog.iterdir():
        if d.is_dir() and VERSION.fullmatch(d.name):
            for jar in d.glob('crownatlas-*.jar'):
                v = jar.stem[len('crownatlas-'):]
                if VERSION.fullmatch(v) and v not in versions:
                    raise ValueError('Missing release ' + v)
    old = catalog / 'playable-versions.md'
    if old.is_file():
        baseline = releases(old.read_text(encoding='utf-8-sig'))
        if baseline != rows[:len(baseline)]:
            raise ValueError('Prior published entries have changed')


def render(rows, catalog=None):
    def guide(v):
        if catalog:
            for name in ('Play.html', 'START-HERE.txt', 'index.html'):
                if (catalog / v / name).is_file():
                    return '<a href="' + v + '/' + name + '">查看本版指南</a>'
        elif v == rows[-1][0]:
            return '<a href="Play.html">查看本版指南</a>'
        return ''
    options = ''.join(f'<option value="{i}">{v}</option>' for i, (v, _, _) in reversed(list(enumerate(rows))))
    cards = []
    for i, (v, change, where) in reversed(list(enumerate(rows))):
        cards.append(f'<article data-n="{i}"><header><b>{v}</b>{guide(v)}</header>'
                     f'<section><p>{escape(change)}</p><p>{escape(where)}</p></section></article>')
    return (TEMPLATE.replace('@current@', rows[-1][0]).replace('@options@', options)
            .replace('@cards@', '\n'.join(cards)))


TEMPLATE = """<!doctype html>
<html lang="zh-Hans"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>山河行记 · 版本手记</title>
<style>
*{box-sizing:border-box}body{margin:0;background:#141f1e;color:#eddfc0;font:16px/1.78 "Microsoft YaHei",sans-serif}
main{width:min(100% - 36px,960px);margin:36px auto 100px}h1{font:600 clamp(30px,5vw,48px)/1.4 STZhongsong,serif;margin:.3em 0}
b,small{color:#ebbe73;font:600 15px/1.75 Consolas,monospace;letter-spacing:.04em}p{margin:.1em 0 .48em}
nav,article{display:flex;gap:22px}article{padding:22px 0 14px;border-top:1px solid #665b43}
article[hidden]{display:none}article header{flex:0 0 190px}article a{display:block;color:#dfc899;font-size:14px}
section p+p,main>p,output{color:#bed1bf;font-size:15px}nav{margin:24px 0;padding:16px 20px;flex-wrap:wrap;align-items:center;background:#24332d;border-left:3px solid #dcb472}
select,input{font:inherit;border-radius:3px;border:1px solid #9e8965;padding:.35em .55em;background:#15241e;color:#faebc5;max-width:100%}
label{display:grid;gap:3px}output{margin-left:auto}a:focus-visible,input:focus-visible,select:focus-visible{outline:2px solid #e3bd74}
@media(max-width:640px){article{display:block}article header{display:flex;justify-content:space-between;flex-wrap:wrap;margin-bottom:8px}nav{gap:12px}label{width:100%}}
</style></head><body><main><small>山河行记　 /　 @current@</small><h1>版本手记</h1>
<p>选上次玩到的版本，只看后来加了什么。较早的独立实验包各有范围，合并情况见整合版条目。退回旧版前，请恢复对应的存档备份。</p>
<nav><label>上次玩到<select id="since"><option value="-1">查看全部记录</option>@options@</select></label>
<label>找玩法或地点<input id="query" type="search" placeholder="例如 马丁、战利品、驮货"></label>
<output id="count" aria-live="polite"></output></nav>
@cards@
</main><script>
const since=document.querySelector('#since'), query=document.querySelector('#query'), cards=document.querySelectorAll('article');
function filter(){
 let n=0;
 const q=query.value.trim().toLowerCase();
 for(const a of cards){a.hidden=+a.dataset.n<=+since.value || !a.textContent.toLowerCase().includes(q); if(!a.hidden)n++;}
 document.querySelector('#count').textContent=n+' 个版本';
}
since.addEventListener('change',filter);query.addEventListener('input',filter);filter();
</script></body></html>"""


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('version')
    where = p.add_mutually_exclusive_group()
    where.add_argument('--catalog', type=Path, help='existing local release root')
    where.add_argument('--bundle', type=Path, help='staging directory for a single distribution')
    args = p.parse_args()
    source = BOOK.read_text(encoding='utf-8-sig')
    rows = releases(source)
    check(args.version, rows, args.catalog)
    dest = args.catalog or args.bundle
    if dest:
        if not dest.is_dir():
            p.error('Output directory does not exist')
        page = render(rows, args.catalog)
        for name, data in [('playable-versions.md', source), ('Versions.html', page)]:
            tmp = dest / (name + '.new')
            tmp.write_bytes(data.encode('utf-8'))
            tmp.replace(dest / name)
    print('PLAYLOG_OK', args.version, 'versions=' + str(len(rows)))


if __name__ == '__main__':
    main()
