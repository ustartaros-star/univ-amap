import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
S = os.path.join(own, 'src', 'com', 'dsheta')


def read(p):
    return io.open(p, encoding='utf-8', newline='').read()


def write(p, s):
    io.open(p, 'w', encoding='utf-8', newline='').write(s)


# ---------- EtaBootstrap ----------
p = os.path.join(S, 'EtaBootstrap.java')
s = read(p)

anchor = '    static final String EX_NAV_BG = "navBg";'
add = anchor + '''
    static final String EX_LIM_X = "limX";
    static final String EX_LIM_Y = "limY";
    static final String EX_LIM_SCALE = "limScale";'''
assert anchor in s
s = s.replace(anchor, add, 1)

# 导航广播里更新限速卡
anchor = '''        boolean nav = isNavigating(type, remainDis, etaText);'''
add = '''        int limitedSpeed = intent.getIntExtra("LIMITED_SPEED", -1);
        SpeedLimitOverlay.update(limitedSpeed, road);

        boolean nav = isNavigating(type, remainDis, etaText);'''
assert anchor in s
s = s.replace(anchor, add, 1)

# apply：限速卡参数
anchor = '''            EtaOverlay.applyConfig();
            NavCardOverlay.applyConfig();
        } else if (CMD_RESET.equals(cmd)) {'''
add = '''            int lx = intent.getIntExtra(EX_LIM_X, EtaConfig.limX);
            int ly = intent.getIntExtra(EX_LIM_Y, EtaConfig.limY);
            float lsc = intent.getFloatExtra(EX_LIM_SCALE, EtaConfig.limScale);
            EtaConfig.applyLim(context, lx, ly, lsc);
            SpeedLimitOverlay.applyConfig();
            EtaOverlay.applyConfig();
            NavCardOverlay.applyConfig();
        } else if (CMD_RESET.equals(cmd)) {'''
assert anchor in s
s = s.replace(anchor, add, 1)

# reset：限速卡刷新
anchor = '''            EtaOverlay.applyConfig();
            NavCardOverlay.applyConfig();
            JctDemoOverlay.refresh(context);'''
if anchor in s:
    s = s.replace(anchor, anchor.replace('JctDemoOverlay.refresh(context);',
                                         'SpeedLimitOverlay.applyConfig();'), 1)
else:
    anchor2 = '''            EtaOverlay.applyConfig();
            NavCardOverlay.applyConfig();
        }'''
    add2 = '''            EtaOverlay.applyConfig();
            NavCardOverlay.applyConfig();
            SpeedLimitOverlay.applyConfig();
        }'''
    if anchor2 in s:
        s = s.replace(anchor2, add2, 1)

# state：限速卡参数
anchor = '            i.putExtra(EX_NAV_BG, EtaConfig.navBgColor);'
add = anchor + '''
            i.putExtra(EX_LIM_X, EtaConfig.limX);
            i.putExtra(EX_LIM_Y, EtaConfig.limY);
            i.putExtra(EX_LIM_SCALE, EtaConfig.limScale);'''
assert anchor in s
s = s.replace(anchor, add, 1)
write(p, s)
print('EtaBootstrap lim wired')

# ---------- GuideBridge：巡航/非导航数据补充 ----------
p = os.path.join(S, 'GuideBridge.java')
s = read(p)
anchor = '''        } catch (Throwable t) {
            Log.w(TAG, "onGuideInfo failed: " + t);
        }
    }'''
add = '''            int limited = intOf(call(d, "getLimitedSpeed"));
            String roadName = str(call(d, "getCurRoadName"));
            if (limited > 0 || roadName.length() > 0) {
                SpeedLimitOverlay.updatePartial(limited, roadName);
            }
        } catch (Throwable t) {
            Log.w(TAG, "onGuideInfo failed: " + t);
        }
    }'''
assert anchor in s
s = s.replace(anchor, add, 1)
# 在 logIconInfo 中补充限速/路名日志
anchor2 = '''            Log.w(TAG, "iconInfo: icon=" + icon + " onlineLen=" + onlineLen
                        + " addIcon='" + add + "' nextNextIcon=" + nn);'''
if anchor2 in s:
    s = s.replace(anchor2, anchor2, 1)
write(p, s)
print('GuideBridge lim wired')

# ---------- SpeedLimitOverlay：部分更新 ----------
p = os.path.join(S, 'SpeedLimitOverlay.java')
s = read(p)
anchor = '''    /** 来自进程内回调（巡航也可能有数据）。 */
    static void updateFromBridge(int speedLimit, String roadName) {
        update(speedLimit, roadName);
    }'''
add = '''    /** 来自进程内回调（巡航也可能有数据）：只补充有值的字段，不清空已有数据。 */
    static void updatePartial(int speedLimit, String roadName) {
        if (speedLimit <= 0 && (roadName == null || roadName.trim().length() == 0)) {
            return;
        }
        update(speedLimit > 0 ? speedLimit : speed,
                roadName != null && roadName.trim().length() > 0 ? roadName.trim() : road);
    }'''
assert anchor in s
s = s.replace(anchor, add, 1)
write(p, s)
print('SpeedLimitOverlay partial update added')
