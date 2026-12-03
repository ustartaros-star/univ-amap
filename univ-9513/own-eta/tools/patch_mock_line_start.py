import io

p = r'C:\Deepseek\Nav9.5.0013\univ-9513\own-eta\mockdrive\src\mockdrive\DriveService.java'
s = io.open(p, encoding='utf-8').read()

old = '''        } else if ("line".equals(m)) {
            double la1 = Nums.d(it, "lat1", START_LAT);
            double lo1 = Nums.d(it, "lon1", START_LON);'''
new = '''        } else if ("line".equals(m)) {
            /* 未指定起点时，和巡航一样从当前定位出发 */
            double la1 = Nums.d(it, "lat1", Double.NaN);
            double lo1 = Nums.d(it, "lon1", Double.NaN);
            if (Double.isNaN(la1) || Double.isNaN(lo1)) {
                try {
                    lm.setTestProviderEnabled(android.location.LocationManager.GPS_PROVIDER, false);
                    lm.removeTestProvider(android.location.LocationManager.GPS_PROVIDER);
                } catch (Throwable ignore) {
                }
                android.location.Location best = null;
                for (String pv : new String[]{
                        android.location.LocationManager.GPS_PROVIDER,
                        android.location.LocationManager.NETWORK_PROVIDER,
                        android.location.LocationManager.PASSIVE_PROVIDER}) {
                    try {
                        android.location.Location l = lm.getLastKnownLocation(pv);
                        if (l != null && (best == null || l.getTime() > best.getTime())) {
                            best = l;
                        }
                    } catch (Throwable ignore) {
                    }
                }
                if (best != null) {
                    la1 = best.getLatitude();
                    lo1 = best.getLongitude();
                } else {
                    la1 = START_LAT;
                    lo1 = START_LON;
                }
                ensureProvider();
            }'''
if old not in s:
    print('MISS line block')
s = s.replace(old, new)
io.open(p, 'w', encoding='utf-8', newline='').write(s)
print('mock patched')
