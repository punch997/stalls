package local.stalls;

import ai.onnxruntime.*;
import android.content.res.AssetManager;
import android.graphics.*;
import java.io.*;
import java.nio.*;
import java.util.*;

/** Checks pictures on the phone for nudity: NudeNet finds bare skin, Marqo's detector judges the whole picture. */
class Guard {
  static final float NUDENET = 0.35f, WHOLE_SURE = 0.9f, WHOLE_MAYBE = 0.6f, SOME_SKIN = 0.1f;
  static final int[] BAD = {2, 3, 4, 6, 14};   // exposed buttocks, female breast, genitals (f), anus, genitals (m)
  final OrtEnvironment env = OrtEnvironment.getEnvironment();
  final OrtSession nude, whole;
  static class Result { String why, scores; }

  Guard(AssetManager c) throws Exception {
    OrtSession.SessionOptions o = new OrtSession.SessionOptions();
    o.setIntraOpNumThreads(1);   // one thread each, four pictures at once: 10x faster than splitting each picture
    o.addConfigEntry("session.intra_op.allow_spinning", "0");
    nude = env.createSession(read(c, "nude.onnx"), o);
    whole = env.createSession(read(c, "nsfw.onnx"), o);
  }
  static byte[] read(AssetManager c, String n) throws IOException { try (InputStream in = c.open(n)) { return in.readAllBytes(); } }

  /** Result.why is null if the picture is fine. */
  Result check(Bitmap src) throws OrtException {
    int w = src.getWidth(), h = src.getHeight(), m = Math.max(w, h);
    // NudeNet: whole picture, padded to a square at the bottom right
    Bitmap sq = draw(src, 320, 320f / m, 0, 0);
    float[][] out; float n = 0;
    try (OnnxTensor t = tensor(sq, false); OrtSession.Result r = nude.run(Collections.singletonMap(nude.getInputNames().iterator().next(), t))) {
      out = ((float[][][]) r.get(0).getValue())[0];
    }
    for (int k : BAD) for (float v : out[4 + k]) n = Math.max(n, v);
    // The other one sees a square, so long pictures are checked in up to three parts
    float s = 384f / Math.min(w, h), e = 0;
    float extra = Math.max(w, h) * s - 384;
    int parts = extra < 90 ? 1 : 3;
    for (int i = 0; i < parts; i++) {
      float off = parts == 1 ? extra / 2 : extra * i / 2;
      e = Math.max(e, whole(draw(src, 384, s, w > h ? -off : 0, w > h ? 0 : -off)));
    }
    Result res = new Result(); res.scores = String.format(Locale.ROOT, "skin %.2f nude %.2f", n, e);
    res.why = n >= NUDENET || e >= WHOLE_SURE || (e >= WHOLE_MAYBE && n >= SOME_SKIN) ? "nudity " + Math.round(100 * Math.max(n, e)) + "%" : null;
    return res;
  }

  /** How likely the whole picture is nude, 0 to 1. */
  float whole(Bitmap b) throws OrtException {
    try (OnnxTensor t = tensor(b, true); OrtSession.Result r = whole.run(Collections.singletonMap("input", t))) {
      float[] v = ((float[][]) r.get(0).getValue())[0]; return (float) (1 / (1 + Math.exp(v[1] - v[0])));   // [nude, fine]
    }
  }

  static Bitmap draw(Bitmap src, int size, float scale, float dx, float dy) {
    while (scale < 0.5f) {   // halve first, so shrinking doesn't skip pixels
      src = Bitmap.createScaledBitmap(src, Math.max(1, src.getWidth() / 2), Math.max(1, src.getHeight() / 2), true); scale *= 2;
    }
    Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(b); c.drawColor(Color.BLACK);
    Matrix m = new Matrix(); m.setScale(scale, scale); m.postTranslate(dx, dy);
    c.drawBitmap(src, m, new Paint(Paint.FILTER_BITMAP_FLAG)); return b;
  }
  /** centred: -1 to 1 instead of 0 to 1. */
  OnnxTensor tensor(Bitmap b, boolean centred) throws OrtException {
    int s = b.getWidth(), n = s * s; int[] px = new int[n]; b.getPixels(px, 0, s, 0, 0, s, s);
    float[] v = new float[n * 3];
    for (int i = 0; i < n; i++) { int p = px[i]; v[i] = (p >> 16 & 255) / 255f; v[i + n] = (p >> 8 & 255) / 255f; v[i + 2 * n] = (p & 255) / 255f; }
    if (centred) for (int i = 0; i < v.length; i++) v[i] = v[i] * 2 - 1;
    FloatBuffer f = ByteBuffer.allocateDirect(n * 12).order(ByteOrder.nativeOrder()).asFloatBuffer();
    f.put(v); f.rewind(); return OnnxTensor.createTensor(env, f, new long[]{1, 3, s, s});
  }
}
