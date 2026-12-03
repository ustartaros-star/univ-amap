import re
p=r"C:\Deepseek\Nav9.5.0013\univ-9513\strings\libCommon.so.txt"
lines=open(p,encoding="latin1").read().split("\n")
# camel-case identifier strings typical of JSON keys
pat=re.compile(r"^[A-Z][A-Za-z0-9]{2,40}$")
cands=sorted(set([l for l in lines if pat.match(l)]))
# filter to likely config keys
kw=("Visiable","Visible","Mode","Width","Height","Top","Left","X","Y","Fps","Dpi","Scale","Car","Road","Eta","Tbt","Cross","Lane","Camera","Building","Traffic","Preview","Amap","Sky","Surface","Window","Display","Ui","Map","Render","Screen","Guide","Card","Theme","Style","Icon","Logo","Text","Path","Board","Eagle","Park","Multi","Projection","Instrument","Config","Json","Alpha","Video","Egl","Layer","Mask")
sel=[c for c in cands if any(k in c for k in kw)]
print(len(cands),len(sel))
open(r"C:\Deepseek\Nav9.5.0013\univ-9513\strings\keys_libCommon.txt","w",encoding="utf-8").write("\n".join(sel))
for c in sel: print(c)
