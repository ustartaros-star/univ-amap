import io
import os
import sys

PROVIDER = (
    '        <provider android:name="com.dsheta.EtaBootstrap" '
    'android:authorities="com.dsheta.eta" '
    'android:exported="false" android:enabled="true"/>\n'
)


def main(manifest_path):
    s = io.open(manifest_path, encoding='utf-8', newline='').read()
    if 'com.dsheta.EtaBootstrap' in s:
        print('manifest already patched')
        return 0
    i = s.find('<application ')
    if i < 0:
        print('application tag not found')
        return 1
    j = s.find('\n', i)
    if j < 0:
        print('application line end not found')
        return 1
    s = s[:j + 1] + PROVIDER + s[j + 1:]
    io.open(manifest_path, 'w', encoding='utf-8', newline='').write(s)
    print('provider inserted into %s' % manifest_path)
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1]))
