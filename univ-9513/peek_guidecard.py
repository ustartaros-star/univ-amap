import json
p=r"C:\Deepseek\Nav9.5.0013\univ-9513\apk\assets\res\HmiRes\guide_card_normal.json"
d=json.load(open(p,encoding="utf-8"))
def walk(o,pre="",depth=0):
    if depth>3: return
    if isinstance(o,dict):
        for k,v in list(o.items())[:40]:
            t=type(v).__name__
            if isinstance(v,(dict,list)): print("  "*depth+f"{k}: {t} len={len(v)}")
            else: print("  "*depth+f"{k}: {t} = {str(v)[:80]}")
            walk(v,pre+"/"+k,depth+1)
    elif isinstance(o,list):
        print("  "*depth+f"[list len={len(o)}]")
        if o: walk(o[0],pre+"[0]",depth+1)
walk(d)
