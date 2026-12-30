"""Builds a text-only language pack (.mtz) for the phone's own system apps.

Usage: python -I build.py <aapt2> <phone apks> <reference apks or -> <translations> <lang> <output.mtz>

Order of preference for every text the phone lacks in <lang>:
  1. the same resource in a reference ROM (an official international ROM you downloaded yourself)
  2. the same English text anywhere in the reference ROM
  3. translations/<lang>/own*.json, then aosp.json
A pack built with a reference ROM contains the phone maker's text: keep it for your own phone, do not publish it.
"""
import collections, concurrent.futures as cf, glob, hashlib, io, json, os, re, subprocess, sys, zipfile
from xml.sax.saxutils import escape

RES = re.compile(r'^    resource 0x[0-9a-f]+ (\w+)/(\S+)')
CFG = re.compile(r'^      \(([^)]*)\) (.*)$', re.S)
PKG = re.compile(r'^Package name=(\S+)')
CJK = re.compile(r'[\u3400-\u9fff]')
WORD = re.compile(r'[^\W\d_]{2,}')
PH = re.compile(r'%(?:\d+\$)?[-+ 0,#]*\d*(?:\.\d+)?[a-zA-Z%]|\{\w*\}|\^\d')
NOT_TEXT = re.compile(r'^(sans|mi(pro|sans)|google-sans)|cubic-bezier|^path\(|^[\w./:-]+$(?<![a-z]{3})|^[a-z][\w]*([._/][\w$]+)+$|https?://\S+$')
REFS = re.compile(r'(@string/[\w.]+)|"((?:[^"\\]|\\.)*)"', re.S)
ITEM = re.compile(r'"((?:[^"\\]|\\.)*)"', re.S)
# Every app loads framework-res at start and looks each entry up by name, so only common texts stay there.
# The rest is shown by these apps, which carry it themselves.
COMMON = re.compile(r'^(cancel|copy|cut|no|yes|ok|paste|paste_as_plain_text|selectAll|search_go|untitled|unknownName|autofill|delete|deleteText|undo|redo|share|replace|textSelectionCABTitle'
                    r'|email|dial|map|browse|sms|translate|accept|decline|allow|deny|action_(menu|mode).*|activity_resolver_use_.*|aerr_(application|application_repeated|close|close_app|restart|wait|process)|anr_.*|app_info'
                    r'|app_running_.*|android_(upgrading_title|start_title)|autofill_save_(no|notnow|yes|never)|autofill_update_yes|call_notification_.*|chooseActivity|whichApplication|whichViewApplication|whichSendApplication|whichHomeApplication'
                    r'|day|days|hour|hours|minute|minutes|today|yesterday|tomorrow|now_string_shortest|time_of_day|date_time_.*|older|global_action_(power_off|restart|lock.*|emergency|screenshot|silent.*|toggle.*)'
                    r'|biometric_(or_screen|dialog|error|not).*|fingerprint_(error|acquired_(partial|insufficient|too)|authenticated|dialog|or_screen).*|face_(error_(not_rec|lockout|timeout)|authenticated|or_screen).*'
                    r'|alert_windows_notification_.*|loading|low_memory|power_off|shutdown_(confirm|progress)|reboot_to_.*|screenshot_edit|usb_(charging|mtp|power)_notification_title|usb_notification_message|adb_active.*'
                    r'|battery_saver_(charged|off)_.*title|wait|dialog_alert_title)$')
SHOWN = re.compile(r'^(perm(lab|desc|group)|policy)')
CARRIERS = ('com.android.settings', 'com.miui.securitycenter')
norm = lambda s: re.sub(r'\s+', ' ', s).strip()


def dump(aapt2, apk, cache):
    """{(type, name): {config: str | list | {quantity: str}}}"""
    key = os.path.join(cache, hashlib.sha1(f'{apk}{os.path.getsize(apk)} refs'.encode()).hexdigest() + '.json')
    if os.path.exists(key):
        with open(key, encoding='utf8') as f:
            p, d = json.load(f)
            return p, {tuple(k.split('/', 1)): v for k, v in d.items()}
    t = subprocess.run([aapt2, 'dump', 'resources', apk], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL).stdout.decode('utf8', 'replace').replace('\r\n', '\n')
    pkg, out, cur, conf, buf = '', {}, None, None, []

    def flush():
        nonlocal buf
        if cur and conf is not None and buf:
            s = '\n'.join(buf)
            if cur[0] == 'string':
                if len(s) > 1 and s[0] == s[-1] == '"': out.setdefault(cur, {})[conf] = s[1:-1]
            else:
                n = re.match(r'\((array|plurals)\) size=(\d+)', s)
                if n and n[1] == 'array':
                    v = ITEM.findall(s)
                    if len(v) == int(n[2]): out.setdefault(cur, {})[conf] = v
                    elif '@string/' in s:  # a list that points at single texts, such as the names of the weekdays
                        v = [a or b for a, b in REFS.findall(s)]
                        if len(v) == int(n[2]): out.setdefault(('refs', cur[1]), {})[conf] = v
                elif n:
                    v = dict(re.findall(r'^\s+(zero|one|two|few|many|other)="(.*?)"$', s, re.M | re.S))
                    if v: out.setdefault(cur, {})[conf] = v
        buf = []
    for line in t.split('\n'):
        m = PKG.match(line)
        if m:
            flush(); cur = None; pkg = pkg or m[1]; continue
        m = RES.match(line)
        if m:
            flush(); conf = None
            cur = (m[1], m[2]) if m[1] in ('string', 'array', 'plurals') else None
            continue
        if not cur:
            continue
        m = CFG.match(line)
        if m and (cur[0] == 'string' and m[2][:1] == '"' or m[2].startswith('(')):
            flush(); conf, buf = m[1], [m[2]]
        elif buf:
            buf.append(line)
    flush()
    with open(key, 'w', encoding='utf8') as f:
        json.dump([pkg, {'/'.join(k): v for k, v in out.items()}], f, ensure_ascii=False)
    return pkg, out


def pick(vals, lang):
    return vals.get(lang) or next((v for k, v in vals.items() if k.startswith(lang + '-r')), None)


def single(d, ref, lang):
    vals = d.get(('string', ref[8:]), {})
    return pick(vals, lang) or sources(vals)[0]


def flat(v):
    return [v] if isinstance(v, str) else list(v.values()) if isinstance(v, dict) else v or []


def sources(vals):
    base = vals.get('')
    en = vals.get('en') or vals.get('en-rUS') or (base if base and not CJK.search(''.join(flat(base))) else None)
    return en, vals.get('zh-rCN') or base


def same(a, b):
    f = lambda s: collections.Counter(re.sub(r'^%([a-z])$', r'%1$\1', x) for x in PH.findall(s) if x != '%%')
    return f(a) == f(b)


def fits(src, new):
    if src is None or type(src) is not type(new):
        return False
    if isinstance(src, list):
        return len(src) == len(new) and all(map(same, src, new))
    if isinstance(src, dict):
        return 'other' in new and same(src.get('other', ''), new['other'])
    return same(src, new)


def xml(k, v):
    t, n = k
    if t == 'string': return f'<string name="{n}">{escape(v)}</string>'
    if t == 'array': return f'<string-array name="{n}">' + ''.join(f'<item>{escape(x)}</item>' for x in v) + '</string-array>'
    return f'<plurals name="{n}">' + ''.join(f'<item quantity="{q}">{escape(x)}</item>' for q, x in v.items()) + '</plurals>'


def main():
    aapt2, phone, ref, tr, lang, out = sys.argv[1:7]
    sys.stdout.reconfigure(encoding='utf8')
    cache = os.path.join(os.path.dirname(os.path.abspath(out)), 'dumps')
    os.makedirs(cache, exist_ok=True)
    run = lambda fs: ex.map(lambda f: (f, *dump(aapt2, f, cache)), fs)
    byname, votes, seen = {}, collections.defaultdict(collections.Counter), {}
    with cf.ThreadPoolExecutor(6) as ex:
        if ref != '-':
            for f, pkg, d in run(sorted(glob.glob(ref + '/**/*.apk', recursive=True))):
                b = byname.setdefault(pkg, {})
                for k, vals in d.items():
                    v, (en, _) = pick(vals, lang), sources(vals)
                    if v is None: continue
                    b[k] = (en, v)
                    if k[0] == 'string' and en: votes[norm(en)][v] += 1
        text = {}
        for f in [f'{tr}/{lang}/aosp.json'] + sorted(glob.glob(f'{tr}/{lang}/own*.json')):
            if os.path.exists(f):
                with open(f, encoding='utf8') as h: text.update(json.load(h))
        text.update({k: c.most_common(1)[0][0] for k, c in votes.items()})
        apps = list(run(sorted(glob.glob(phone + '/*.apk'))))
    left, tot, rare = {}, collections.Counter(), []
    apps.sort(key=lambda a: a[1] != 'android')
    with zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED) as z:
        z.writestr('description.xml', f'<?xml version="1.0" encoding="utf-8"?>\n<MIUI-Theme><title>Tối ưu Xiaomi {lang}</title>'
                   '<designer>Tối ưu Xiaomi contributors</designer><author>Tối ưu Xiaomi contributors</author><version>1.0</version>'
                   '<uiVersion>17</uiVersion><resourceType>theme</resourceType><miuiAdapterVersion>4.0</miuiAdapterVersion></MIUI-Theme>')
        for f, pkg, d in apps:
            module, rows, n, done = os.path.basename(f)[:-4], [], collections.Counter(), {}
            # Shortened names (Camera: fw0, fzh...) mean something else in every version, so there only the text itself counts.
            official = {k: v for k, v in byname.get(pkg, {}).items() if len(k[1]) > 3 or (e := sources(d.get(k, {}))[0]) and e == v[0]}
            for k, vals in d.items():
                en, zh = sources(vals)
                src = en or zh
                if k[0] in ('plurals', 'refs'): continue  # the theme loader ignores plurals; lists of references follow below
                words = [s for s in flat(src) if WORD.search(PH.sub('', s)) and not NOT_TEXT.search(s)]
                ready = k in official and fits(src, official[k][1]) and official[k][1] != src
                if not words and not ready: continue
                # One language only and no Chinese: an internal value such as a package or icon name, not text to read.
                if not ready and len(vals) < 2 and not CJK.search(''.join(flat(src))): continue
                n['all'] += 1
                if pick(vals, lang) is not None: n['had'] += 1; continue
                v, how = None, ''
                if k in official and fits(src, official[k][1]): v, how = official[k][1], 'official'
                if v is None:
                    if k[0] == 'string':
                        c = text.get(norm(src))
                        if c and same(src, c): v, how = c, 'text'
                    elif k[0] == 'array':
                        c = [text.get(norm(s), s if not WORD.search(s) or NOT_TEXT.search(s) else None) for s in src]
                        if None not in c and fits(src, c): v, how = c, 'text'
                    else:
                        c = text.get(norm(src.get('other', '')))
                        if c and same(src['other'], c): v, how = {'other': c}, 'text'
                if v is None:
                    n['left'] += 1; left.setdefault(module, {})['/'.join(k)] = {'en': en, 'zh': zh}
                    continue
                n[how] += 1
                if k[0] == 'string': done['@string/' + k[1]] = v
                if v == src: continue
                if pkg == 'android' and not COMMON.match(k[1]):
                    if SHOWN.match(k[1]): rare.append(xml(k, v).replace(' name=', ' package="android" name=', 1))
                else: rows.append(xml(k, v))
            # The phone reads the texts of such a list without asking the theme, so the pack has to carry the whole list.
            for k, vals in d.items() if pkg != 'android' else ():
                if k[0] != 'refs' or pick(vals, lang) is not None: continue
                v = [done.get(x) or (single(d, x, lang) if x.startswith('@') else x) for x in sources(vals)[0] or sources(vals)[1] or []]
                if None not in v and any(x in done for x in sources(vals)[0] or sources(vals)[1] or []): rows.append(xml(('array', k[1]), v))
            if module in CARRIERS: rows += rare
            tot += n
            print(f"{module:34} text {n['all']:6} had {n['had']:6} official {n['official']:6} same text {n['text']:5} left {n['left']:5} entries {len(rows):5}")
            if rows:
                body = "<?xml version='1.0' encoding='utf-8'?>\n<MIUI_Theme_Values>\n" + '\n'.join(rows) + '\n</MIUI_Theme_Values>\n'
                b = io.BytesIO()
                with zipfile.ZipFile(b, 'w', zipfile.ZIP_DEFLATED) as m:
                    m.writestr('theme_values.xml', body); m.writestr('nightmode/theme_values.xml', body)  # dark mode reads only the second
                z.writestr(module, b.getvalue())
    with open(out + '.left.json', 'w', encoding='utf8') as h:
        json.dump(left, h, ensure_ascii=False, indent=0)
    print(f"TOTAL text {tot['all']} covered {(tot['all'] - tot['left']) * 100 / max(tot['all'], 1):.1f}% left {tot['left']}; {os.path.getsize(out) // 1024} KB")


main()