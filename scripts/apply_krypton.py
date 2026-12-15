#!/usr/bin/env python3
"""Skayber: adds the Krypton Wrapper (NG-GL4ES, from Zalith Launcher 2) renderer. Idempotent.
Usage: python3 scripts/apply_krypton.py [path/to/main]"""
import sys, os
root = sys.argv[1] if len(sys.argv) > 1 else "app_mojo/src/main"
J = os.path.join(root, "java/git/artdeell/mojo")
def edit(path, old, new, marker):
    s = open(path, encoding="utf8").read()
    if marker in s: print("skip (already):", path); return
    if old not in s: sys.exit("ERROR: anchor not found in %s: %s" % (path, old))
    open(path, "w", encoding="utf8").write(s.replace(old, new, 1)); print("ok:", path)
def j(rel): return os.path.join(J, rel)

edit(j("game/renderer/def/Renderers.java"), "    public static final String GL4ES_RENDERER",
 '    public static final String KRYPTON_RENDERER = "opengles3_krypton";\n    public static final String GL4ES_RENDERER', "KRYPTON_RENDERER")
imp = "import static git.artdeell.mojo.game.renderer.def.Renderers.MESA_RENDERER;"
edit(j("game/renderer/GameRenderer.java"), imp, imp + "\nimport static git.artdeell.mojo.game.renderer.def.Renderers.KRYPTON_RENDERER;", "KRYPTON_RENDERER;")
edit(j("game/renderer/GameRenderer.java"), "            case MOBILEGLUES_RENDERER: return new GLESRenderSpec.MobileGluesRenderSpec();",
 "            case MOBILEGLUES_RENDERER: return new GLESRenderSpec.MobileGluesRenderSpec();\n            case KRYPTON_RENDERER: return new GLESRenderSpec.KryptonRenderSpec();", "KryptonRenderSpec")
edit(j("game/renderer/RendererCache.java"), imp, imp + "\nimport static git.artdeell.mojo.game.renderer.def.Renderers.KRYPTON_RENDERER;", "KRYPTON_RENDERER;")
edit(j("game/renderer/RendererCache.java"), "MOBILEGLUES_RENDERER, LTW_RENDERER,", "MOBILEGLUES_RENDERER, KRYPTON_RENDERER, LTW_RENDERER,", "MOBILEGLUES_RENDERER, KRYPTON_RENDERER")
edit(j("game/renderer/impl/GLESRenderSpec.java"), "    public static class GL4ESRenderSpec extends GLESRenderSpec {", '''    /** Skayber: Krypton Wrapper (NG-GL4ES) taken from Zalith Launcher 2 (GPL-3.0). */
    public static class KryptonRenderSpec extends GLESRenderSpec {
        public boolean compatibleDevice(Context context) {
            return JREUtils.getDetectedVersion() >= 3 && new File(Tools.NATIVE_LIB_DIR, this.library()).exists();
        }
        public void setupEnvironment(Context context, Map<String, String> envMap) {
            super.setupEnvironment(context, envMap);
            envMap.put("LIBGL_USE_MC_COLOR", "1");
            envMap.put("LIBGL_GL", "31");
            envMap.put("LIBGL_ES", "3");
            envMap.put("LIBGL_NORMALIZE", "1");
        }
        public String name() { return "Krypton Wrapper"; }
        public int displayName() { return R.string.mcl_setting_renderer_krypton; }
        public String tag() { return Renderers.KRYPTON_RENDERER; }
        public String library() { return "libng_gl4es.so"; }
        protected int glesVersion() { return 3; }
    }

    public static class GL4ESRenderSpec extends GLESRenderSpec {''', "class KryptonRenderSpec")

for d, txt in (("values", "Krypton Wrapper (OpenGL 3.1) - GLES 3"), ("values-ar", "Krypton Wrapper (OpenGL 3.1) - GLES 3 / كل المعالجات")):
    p = os.path.join(root, "res", d, "skayber_renderers.xml")
    line = '    <string name="mcl_setting_renderer_krypton">%s</string>\n' % txt
    if os.path.exists(p):
        s = open(p, encoding="utf8").read()
        if "mcl_setting_renderer_krypton" in s: print("skip (already):", p); continue
        open(p, "w", encoding="utf8").write(s.replace("</resources>", line + "</resources>")); print("ok:", p)
    else:
        os.makedirs(os.path.dirname(p), exist_ok=True)
        open(p, "w", encoding="utf8").write('<?xml version="1.0" encoding="utf-8"?>\n<resources>\n' + line + '</resources>\n'); print("created:", p)
print("done")
