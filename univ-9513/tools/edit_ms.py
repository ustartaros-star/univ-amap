"""Edit assets/res/HmiRes/MultipleScreen.json of the Unib-V Amap auto 9.5.0 mod.

Usage:
  python edit_ms.py <in.json> <out.json> <json-patch-file>

Patch file is JSON: {"Modify": {"UiConfigLargeGuideMode2": {"ViewTbtShowMode": 2, ...}}, "MapConfigs": ...}
Simply: top-level object mapping config-group -> name -> {key: value}.
Supported groups: UiConfigs, MapConfigs, RenderConfigs, SurfaceConfigs.
"""
import json
import sys
from collections import OrderedDict


def main():
    src, dst, patchfile = sys.argv[1:4]
    with open(src, encoding='utf-8') as f:
        doc = json.load(f, object_pairs_hook=OrderedDict)
    with open(patchfile, encoding='utf-8-sig') as f:
        ops = json.load(f, object_pairs_hook=OrderedDict)
    for group, items in ops.items():
        if group.startswith('_'):
            continue
        if group not in doc:
            raise SystemExit('group %s not found' % group)
        for name, kv in items.items():
            if name not in doc[group]:
                raise SystemExit('config %s/%s not found' % (group, name))
            for k, v in kv.items():
                old = doc[group][name].get(k, '<<missing>>')
                doc[group][name][k] = v
                print('%s/%s.%s: %r -> %r' % (group, name, k, old, v))
    with open(dst, 'w', encoding='utf-8') as f:
        json.dump(doc, f, ensure_ascii=False, indent=4)
    print('written', dst)


if __name__ == '__main__':
    main()
