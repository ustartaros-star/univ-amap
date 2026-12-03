import zipfile, hashlib, os
a=r"C:\Deepseek\Nav9.5.0013\长安高德-车机版-导向卡TBT2.apk"
b=r"C:\Deepseek\Nav9.5.0013\长安高德-车机版-服务区定位修复.apk"
za, zb = zipfile.ZipFile(a), zipfile.ZipFile(b)
na = {i.filename: i for i in za.infolist()}
nb = {i.filename: i for i in zb.infolist()}
print("only in A:", len(set(na)-set(nb)), "only in B:", len(set(nb)-set(na)))
diff=[]
for n in sorted(set(na)&set(nb)):
    ia, ib = na[n], nb[n]
    if ia.CRC != ib.CRC or ia.file_size != ib.file_size or ia.compress_size != ib.compress_size:
        diff.append((n, ia.file_size, ib.file_size, ia.compress_size, ib.compress_size, ia.compress_type, ib.compress_type))
print("diff entries:", len(diff))
for d in diff: print("  ", d)
