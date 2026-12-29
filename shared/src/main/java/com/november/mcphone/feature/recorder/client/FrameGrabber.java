package com.november.mcphone.feature.recorder.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.november.mcphone.MCphone;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;

import java.nio.ByteBuffer;

/**
 * Dual-PBO asynchronous OpenGL framebuffer reader with safe synchronous glReadPixels fallback.
 * Performs vertical flip and fast bilinear scaling to target even dimensions off the render thread.
 */
public final class FrameGrabber {

    private final int[] pbos = new int[2];
    private boolean pboSupported = true;
    private boolean pboInitialized = false;
    private int pboWriteIndex = 0;
    private boolean pboPrimed = false;
    private int allocatedCapacity = 0;
    private int lastSrcW = 0;
    private int lastSrcH = 0;
    private ByteBuffer syncScratch;

    /**
     * Captures bottom-up RGB24 frame bytes from {@code target} on the render thread.
     * May return null on the very first PBO warmup frame.
     */
    public byte[] grabBottomUpRgb(RenderTarget target) {
        if (target == null) return null;
        int w = target.width;
        int h = target.height;
        if (w <= 0 || h <= 0) return null;

        int byteCount = w * h * 3;
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);

        if (pboSupported) {
            byte[] async = tryGrabPbo(w, h, byteCount);
            if (pboSupported) {
                return async;
            }
        }
        return grabSync(w, h, byteCount);
    }

    private byte[] tryGrabPbo(int w, int h, int byteCount) {
        try {
            if (!pboInitialized || byteCount != allocatedCapacity || w != lastSrcW || h != lastSrcH) {
                releasePbos();
                GL15.glGenBuffers(pbos);
                if (pbos[0] == 0 || pbos[1] == 0) {
                    pboSupported = false;
                    releasePbos();
                    return null;
                }
                for (int id : pbos) {
                    GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, id);
                    GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, byteCount, GL15.GL_STREAM_READ);
                }
                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
                allocatedCapacity = byteCount;
                lastSrcW = w;
                lastSrcH = h;
                pboWriteIndex = 0;
                pboPrimed = false;
                pboInitialized = true;
            }

            int writeIdx = pboWriteIndex;
            int readIdx = 1 - writeIdx;

            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbos[writeIdx]);
            GL11.glReadPixels(0, 0, w, h, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, 0L);

            byte[] result = null;
            if (pboPrimed) {
                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbos[readIdx]);
                ByteBuffer mapped = GL15.glMapBuffer(GL21.GL_PIXEL_PACK_BUFFER, GL15.GL_READ_ONLY);
                if (mapped != null) {
                    result = new byte[byteCount];
                    mapped.position(0);
                    mapped.get(result, 0, Math.min(byteCount, mapped.remaining()));
                    GL15.glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER);
                }
            }

            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
            pboWriteIndex = readIdx;
            pboPrimed = true;
            return result;
        } catch (Throwable t) {
            pboSupported = false;
            MCphone.LOGGER.warn("[MCphone] Async PBO readback unsupported, falling back to synchronous glReadPixels: {}", t.toString());
            try { GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0); } catch (Throwable ignored) {}
            releasePbos();
            return null;
        }
    }

    private byte[] grabSync(int w, int h, int byteCount) {
        if (syncScratch == null || syncScratch.capacity() < byteCount) {
            syncScratch = BufferUtils.createByteBuffer(byteCount);
        }
        syncScratch.clear();
        GL11.glReadPixels(0, 0, w, h, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, syncScratch);
        syncScratch.position(0);
        byte[] result = new byte[byteCount];
        syncScratch.get(result, 0, byteCount);
        return result;
    }

    public void dispose() {
        releasePbos();
        pboPrimed = false;
        allocatedCapacity = 0;
        syncScratch = null;
    }

    private void releasePbos() {
        if (!pboInitialized && pbos[0] == 0 && pbos[1] == 0) return;
        for (int i = 0; i < pbos.length; i++) {
            if (pbos[i] != 0) {
                try { GL15.glDeleteBuffers(pbos[i]); } catch (Throwable ignored) {}
                pbos[i] = 0;
            }
        }
        pboInitialized = false;
    }

    /**
     * Converts OpenGL bottom-up RGB24 buffer to top-down RGB24 scaled cleanly to (dstW, dstH).
     */
    public static byte[] flipAndScale(byte[] bottomUp, int srcW, int srcH, int dstW, int dstH) {
        if (srcW == dstW && srcH == dstH) {
            byte[] flipped = new byte[dstW * dstH * 3];
            int rowStride = srcW * 3;
            for (int y = 0; y < srcH; y++) {
                int srcOff = (srcH - 1 - y) * rowStride;
                int dstOff = y * rowStride;
                System.arraycopy(bottomUp, srcOff, flipped, dstOff, rowStride);
            }
            return flipped;
        }

        byte[] out = new byte[dstW * dstH * 3];
        int srcStride = srcW * 3;
        int dstStride = dstW * 3;
        for (int dy = 0; dy < dstH; dy++) {
            // Map top-down dy to OpenGL bottom-up sy
            float v = (dy + 0.5f) / dstH;
            int syTopDown = Math.min(srcH - 1, Math.max(0, (int) (v * srcH)));
            int syBottomUp = srcH - 1 - syTopDown;
            int srcRow = syBottomUp * srcStride;
            int dstRow = dy * dstStride;
            for (int dx = 0; dx < dstW; dx++) {
                int sx = Math.min(srcW - 1, (dx * srcW) / dstW);
                int sp = srcRow + sx * 3;
                int dp = dstRow + dx * 3;
                out[dp] = bottomUp[sp];
                out[dp + 1] = bottomUp[sp + 1];
                out[dp + 2] = bottomUp[sp + 2];
            }
        }
        return out;
    }

    public static int ensureEven(int v) {
        int clamped = Math.max(16, v);
        return (clamped & 1) == 0 ? clamped : clamped - 1;
    }
}
