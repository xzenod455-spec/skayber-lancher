#!/usr/bin/env python3
"""Skayber v20: adds the MobileGlues renderer + auto fallback. Idempotent. Usage: python3 scripts/apply_mobileglues.py [path/to/main]"""
import sys, os
root = sys.argv[1] if len(sys.argv) > 1 else "app_mojo/src/main"
J = os.path.join(root, "java/git/artdeell/mojo")
def edit(rel, old, new, marker):
    p = os.path.join(J, rel); s = open(p, encoding="utf8").read()
    if marker in s: print("skip (already):", rel, marker); return
    if old not in s: sys.exit("ERROR: anchor not found in %s: %s" % (rel, old))
    open(p, "w", encoding="utf8").write(s.replace(old, new, 1)); print("ok:", rel)

edit("game/renderer/def/Renderers.java", "    public static final String GL4ES_RENDERER",
 '    public static final String MOBILEGLUES_RENDERER = "opengles3_mobileglues";\n    public static final String GL4ES_RENDERER', "MOBILEGLUES_RENDERER")
imp = "import static git.artdeell.mojo.game.renderer.def.Renderers.MESA_RENDERER;"
edit("game/renderer/GameRenderer.java", imp, imp + "\nimport static git.artdeell.mojo.game.renderer.def.Renderers.MOBILEGLUES_RENDERER;", "MOBILEGLUES_RENDERER;")
edit("game/renderer/GameRenderer.java", "            case LTW_RENDERER: return new GLESRenderSpec.LTWRenderSpec();",
 "            case LTW_RENDERER: return new GLESRenderSpec.LTWRenderSpec();\n            case MOBILEGLUES_RENDERER: return new GLESRenderSpec.MobileGluesRenderSpec();", "MobileGluesRenderSpec")
edit("game/renderer/RendererCache.java", imp, imp + "\nimport static git.artdeell.mojo.game.renderer.def.Renderers.MOBILEGLUES_RENDERER;", "MOBILEGLUES_RENDERER;")
edit("game/renderer/RendererCache.java", "GL4ES_RENDERER, LTW_RENDERER,", "GL4ES_RENDERER, MOBILEGLUES_RENDERER, LTW_RENDERER,", "GL4ES_RENDERER, MOBILEGLUES_RENDERER")
edit("game/renderer/impl/GLESRenderSpec.java", "    public static class GL4ESRenderSpec extends GLESRenderSpec {", '''    /** Skayber: MobileGlues (OpenGL 4.0 over GLES 3). libmobileglues.so is LGPL-2.1 (MobileGL-Dev). */
    public static class MobileGluesRenderSpec extends GLESRenderSpec {
        public boolean compatibleDevice(Context context) {
            return JREUtils.getDetectedVersion() >= 3 && new File(Tools.NATIVE_LIB_DIR, this.library()).exists();
        }
        public void setupEnvironment(Context context, Map<String, String> envMap) {
            super.setupEnvironment(context, envMap);
            File dir = new File(Tools.DIR_CACHE, "mobileglues");
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            envMap.put("MG_DIR_PATH", dir.getAbsolutePath());
        }
        public String name() { return "MobileGlues"; }
        public int displayName() { return R.string.mcl_setting_renderer_mobileglues; }
        public String tag() { return Renderers.MOBILEGLUES_RENDERER; }
        public String library() { return "libmobileglues.so"; }
        protected int glesVersion() { return 3; }
    }

    public static class GL4ESRenderSpec extends GLESRenderSpec {''', "class MobileGluesRenderSpec")
edit("utils/jre/GameRunner.java",
 "            RenderSpec ltw = GameRenderer.getKnownRenderer(Renderers.LTW_RENDERER);\n            boolean ltwSupported = ltw != null && ltw.compatibleDevice(activity);",
 "            RenderSpec ltw = GameRenderer.getKnownRenderer(Renderers.LTW_RENDERER);\n            if (ltw == null || !ltw.compatibleDevice(activity)) {\n                // Skayber: LTW unavailable -> fall back to MobileGlues\n                RenderSpec mg = GameRenderer.getKnownRenderer(Renderers.MOBILEGLUES_RENDERER);\n                if (mg != null && mg.compatibleDevice(activity)) ltw = mg;\n            }\n            boolean ltwSupported = ltw != null && ltw.compatibleDevice(activity);",
 "Skayber: LTW unavailable")
print("done")
