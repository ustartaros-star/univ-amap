"""Add an InstrumentPannelSmall screen (WindowId 1002) to MultipleScreen.json.

The Small package (libcmb_InstrumentPannelSmallPackage.so) contains a compact
native guide card: cl_instrument_pannel_small_guide_info_card / _tbt_card /
_2d_cross / _info_dist.  If the native framework hosts WindowId 1002 the app can
render that card natively on the cluster display.

usage: python make_small_screen.py <in.json> <out.json> [--w 512 --h 640]
"""
import json
import sys
from collections import OrderedDict


def main():
    src, dst = sys.argv[1:3]
    w, h = 512, 640
    if '--w' in sys.argv:
        w = int(sys.argv[sys.argv.index('--w') + 1])
    if '--h' in sys.argv:
        h = int(sys.argv[sys.argv.index('--h') + 1])
    doc = json.load(open(src, encoding='utf-8'), object_pairs_hook=OrderedDict)

    # --- surface ---
    doc['SurfaceConfigs']['SmallScreenSurface'] = OrderedDict([
        ('RemoveSurface', 0),
        ('SurfaceWidth', w),
        ('CreateSurfaceWhenInit', 1),
        ('IsVideoMultiCast', 0),
        ('EGLAlphaSize', 8),
        ('VideoEncodingType', 0),
        ('VideoEncodingMode', 0),
        ('IsSurfaceVisiable', 1),
        ('SurfaceRenderType', 1),
        ('DisplayName', ''),
        ('SurfaceHeight', h),
        ('IsMainScreenForegroundStopRender', 0),
        ('WindowId', 1002),
        ('IsSeparateRender', 1),
        ('EglRGB888', 0),
    ])

    # --- map config: no map, engine only feeds the card data ---
    doc['MapConfigs']['MapConfigSmallGuideMode1'] = OrderedDict([
        ('CrossViewWidth', -1), ('CrossViewStartY', -1), ('TmcConfig', 0),
        ('PreviewScreenBottom', 0), ('IsTrafficEventVisiable', 0), ('MapViewMode', 0),
        ('PreviewScreenRight', 0), ('CarpositionN', -1), ('IsCameraVisiable', 0),
        ('IsOnlyShowCrossImage', 0), ('CarpositionHoriz', 0.5),
        ('MapStyleFileNameDay', ''), ('Is3DBuildingVisiable', 0), ('SkyDayNightMode', 0),
        ('IsBuildingTextureVisiable', 0), ('IsMultiRouteVisiable', 0), ('AmapLogoTop', 0),
        ('IsEagleEyeEnabled', 0), ('IsCarVisiable', 0), ('MapDayNightMode', 0),
        ('CrossViewType', 0), ('IsSimple3DEnabled', 0), ('PreviewScreenTop', 0),
        ('PreviewScreenLeft', 0), ('MapCenterType', 0), ('IsPathBoardVisiable', 0),
        ('Carposition', 0.75), ('AmapLogoLeft', 0), ('CrossViewStartX', -1),
        ('CrossViewHeight', -1), ('MapStyleFileNameNight', ''),
        ('IsRecommendParkVisiable', 0), ('MapScaleConfig', 0),
    ])

    # --- render config: UI only, full surface ---
    doc['RenderConfigs']['RenderConfigSmallGuideMode1'] = OrderedDict([
        ('MapLeft', 0), ('SurfaceWidth', w), ('IsLayerMaskEnabled', 0), ('MapTop', 0),
        ('Dpi', 240), ('IsUiVisiable', 1), ('MapTextScale', -1), ('UiWidth', -1),
        ('Fps', 30), ('UiHeight', -1), ('SurfaceHeight', h), ('UiTop', 0),
        ('LongitudePerPixel', -1), ('SurfaceTop', 0), ('SurfaceLeft', 0),
        ('IsMapVisiable', 0), ('MapWidth', w), ('MapHeight', h), ('UiLeft', -1),
    ])
    doc['RenderConfigs']['RenderConfigSmallCruiseMode1'] = OrderedDict(
        doc['RenderConfigs']['RenderConfigSmallGuideMode1'])

    # --- ui config: everything on ---
    ui = OrderedDict([
        ('IsScaleViewVisiable', 0), ('IsCurrentRoadNameVisiable', 1), ('IsSearchVisiable', 0),
        ('IsHomeAndCompanyVisiable', 0), ('ViewTbtShowMode', 2), ('IsEtaVisiable', 1),
        ('IsLaneVisiable', 1),
    ])
    doc['UiConfigs']['UiConfigSmallGuideMode1'] = OrderedDict(ui)
    doc['UiConfigs']['UiConfigSmallCruiseMode1'] = OrderedDict(ui)

    # --- screens ---
    doc['Screens']['InstrumentPannelSmall'] = OrderedDict([
        ('Surface', 'SmallScreenSurface'),
        ('Modes', [OrderedDict([
            ('Guide', OrderedDict([
                ('Map', 'MapConfigSmallGuideMode1'),
                ('Render', 'RenderConfigSmallGuideMode1'),
                ('Ui', 'UiConfigSmallGuideMode1'),
            ])),
            ('Cruise', OrderedDict([
                ('Map', 'MapConfigSmallGuideMode1'),
                ('Render', 'RenderConfigSmallCruiseMode1'),
                ('Ui', 'UiConfigSmallCruiseMode1'),
            ])),
        ])]),
    ])

    json.dump(doc, open(dst, 'w', encoding='utf-8'), ensure_ascii=False, indent=4)
    print('written', dst, 'surface %dx%d windowId=1002' % (w, h))


if __name__ == '__main__':
    main()
