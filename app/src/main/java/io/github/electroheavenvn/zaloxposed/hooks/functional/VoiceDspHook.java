package io.github.electroheavenvn.zaloxposed.hooks.functional;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.MediaSyncEvent;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.AutomaticGainControl;
import android.media.audiofx.NoiseSuppressor;

import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.HookHealthRegistry;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;
import io.github.electroheavenvn.zaloxposed.utilities.MediaRecorderDspSession;
import io.github.electroheavenvn.zaloxposed.utilities.VoiceDspProcessor;

import java.io.File;
import java.io.FileDescriptor;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Real-time Voice DSP Hook on Android's AudioRecord PCM16 capture pipeline.
 * Applies user-configured Noise Gate, 3-Band EQ, Pitch Shifter, Gain + Limiter,
 * and optional hardware NoiseSuppressor / AcousticEchoCanceler / AutomaticGainControl
 * across all Zalo voice messages and voice/video calls without version-fragile offsets.
 */
public class VoiceDspHook extends BaseHook
{
    private static final class RecordDspState
    {
        final VoiceDspProcessor processor;
        NoiseSuppressor ns;
        AcousticEchoCanceler aec;
        AutomaticGainControl agc;
        int hwAppliedRevision = -1;

        RecordDspState(int sampleRate, int channels)
        {
            this.processor = new VoiceDspProcessor(sampleRate, channels);
        }

        void applyHardwareFxIfNeeded(AudioRecord rec)
        {
            int rev = Config.getVoiceDspRevision();
            if (rev == hwAppliedRevision) return;
            hwAppliedRevision = rev;

            boolean enabled = Config.getVoiceDspEnabled();
            if (!enabled)
            {
                releaseHardwareFx();
                return;
            }
            int sessionId;
            try
            {
                sessionId = rec.getAudioSessionId();
                if (sessionId <= 0) return;
            }
            catch (Throwable ignored)
            {
                return;
            }

            // During NUKE VOICE mode, force hardware NS/AEC/AGC off so Android's
            // DSP chip doesn't crush the Discord-style loud mic rumble & overdrive.
            boolean nuke = Config.getVoiceDspNukeEnabled();
            syncNoiseSuppressor(sessionId, !nuke && Config.getVoiceDspHwNs());
            syncAec(sessionId, !nuke && Config.getVoiceDspHwAec());
            syncAgc(sessionId, !nuke && Config.getVoiceDspHwAgc());
        }

        private void syncNoiseSuppressor(int sessionId, boolean wantOn)
        {
            try
            {
                if (!wantOn)
                {
                    if (ns != null)
                    {
                        try { ns.setEnabled(false); ns.release(); } catch (Throwable ignored) {}
                        ns = null;
                    }
                    return;
                }
                if (ns == null && NoiseSuppressor.isAvailable())
                {
                    ns = NoiseSuppressor.create(sessionId);
                }
                if (ns != null) ns.setEnabled(true);
            }
            catch (Throwable ignored) {}
        }

        private void syncAec(int sessionId, boolean wantOn)
        {
            try
            {
                if (!wantOn)
                {
                    if (aec != null)
                    {
                        try { aec.setEnabled(false); aec.release(); } catch (Throwable ignored) {}
                        aec = null;
                    }
                    return;
                }
                if (aec == null && AcousticEchoCanceler.isAvailable())
                {
                    aec = AcousticEchoCanceler.create(sessionId);
                }
                if (aec != null) aec.setEnabled(true);
            }
            catch (Throwable ignored) {}
        }

        private void syncAgc(int sessionId, boolean wantOn)
        {
            try
            {
                if (!wantOn)
                {
                    if (agc != null)
                    {
                        try { agc.setEnabled(false); agc.release(); } catch (Throwable ignored) {}
                        agc = null;
                    }
                    return;
                }
                if (agc == null && AutomaticGainControl.isAvailable())
                {
                    agc = AutomaticGainControl.create(sessionId);
                }
                if (agc != null) agc.setEnabled(true);
            }
            catch (Throwable ignored) {}
        }

        void releaseHardwareFx()
        {
            if (ns != null)
            {
                try { ns.release(); } catch (Throwable ignored) {}
                ns = null;
            }
            if (aec != null)
            {
                try { aec.release(); } catch (Throwable ignored) {}
                aec = null;
            }
            if (agc != null)
            {
                try { agc.release(); } catch (Throwable ignored) {}
                agc = null;
            }
            hwAppliedRevision = -1;
        }
    }

    private final Map<AudioRecord, RecordDspState> states = new WeakHashMap<>();
    private final Map<MediaRecorder, MediaRecorderDspSession> mrSessions = new WeakHashMap<>();

    private MediaRecorderDspSession getOrCreateMrSession(MediaRecorder mr)
    {
        synchronized (mrSessions)
        {
            MediaRecorderDspSession s = mrSessions.get(mr);
            if (s == null)
            {
                s = new MediaRecorderDspSession();
                mrSessions.put(mr, s);
            }
            return s;
        }
    }

    private MediaRecorderDspSession getMrSession(MediaRecorder mr)
    {
        synchronized (mrSessions)
        {
            return mrSessions.get(mr);
        }
    }

    private MediaRecorderDspSession removeMrSession(MediaRecorder mr)
    {
        synchronized (mrSessions)
        {
            return mrSessions.remove(mr);
        }
    }

    private RecordDspState getOrCreateState(AudioRecord rec)
    {
        synchronized (states)
        {
            RecordDspState st = states.get(rec);
            if (st == null)
            {
                int sr = 16000;
                int ch = 1;
                try { sr = rec.getSampleRate(); } catch (Throwable ignored) {}
                try { ch = Math.max(1, rec.getChannelCount()); } catch (Throwable ignored) {}
                st = new RecordDspState(sr, ch);
                states.put(rec, st);
            }
            return st;
        }
    }

    private void releaseState(AudioRecord rec)
    {
        if (rec == null) return;
        RecordDspState st;
        synchronized (states)
        {
            st = states.remove(rec);
        }
        if (st != null) st.releaseHardwareFx();
    }

    private static boolean isPcm16(AudioRecord rec)
    {
        try
        {
            return rec.getAudioFormat() == AudioFormat.ENCODING_PCM_16BIT;
        }
        catch (Throwable ignored)
        {
            return false;
        }
    }

    @Override
    public void hook() throws Throwable
    {
        hookLifecycle();
        hookReadShort(short[].class, int.class, int.class);
        hookReadShort(short[].class, int.class, int.class, int.class);
        hookReadByte(byte[].class, int.class, int.class);
        hookReadByte(byte[].class, int.class, int.class, int.class);
        hookReadByteBuffer(ByteBuffer.class, int.class);
        hookReadByteBuffer(ByteBuffer.class, int.class, int.class);
        hookMediaRecorder();
        HookHealthRegistry.report("voice_dsp", "Voice DSP & Nuke Mic", "Voice DSP & Nuke Mic", true, "AudioRecord + MediaRecorder AAC");
        Logger.i("VoiceDspHook: AudioRecord + MediaRecorder DSP hooks installed");
    }

    private void hookMediaRecorder()
    {
        hookMrConfig("setAudioSource", new Class<?>[]{int.class}, (s, args) -> s.setAudioSource((Integer) args[0]));
        hookMrConfig("setVideoSource", new Class<?>[]{int.class}, (s, args) -> s.setVideoSource());
        hookMrConfig("setOutputFormat", new Class<?>[]{int.class}, (s, args) -> s.setOutputFormat((Integer) args[0]));
        hookMrConfig("setAudioEncoder", new Class<?>[]{int.class}, (s, args) -> s.setAudioEncoder((Integer) args[0]));
        hookMrConfig("setAudioChannels", new Class<?>[]{int.class}, (s, args) -> s.setAudioChannels((Integer) args[0]));
        hookMrConfig("setAudioSamplingRate", new Class<?>[]{int.class}, (s, args) -> s.setAudioSamplingRate((Integer) args[0]));
        hookMrConfig("setAudioEncodingBitRate", new Class<?>[]{int.class}, (s, args) -> s.setAudioEncodingBitRate((Integer) args[0]));
        hookMrConfig("setOutputFile", new Class<?>[]{String.class}, (s, args) -> s.setOutputFilePath((String) args[0]));
        hookMrConfig("setOutputFile", new Class<?>[]{File.class}, (s, args) -> s.setOutputFile((File) args[0]));
        hookMrConfig("setOutputFile", new Class<?>[]{FileDescriptor.class}, (s, args) -> s.setOutputFileDescriptor((FileDescriptor) args[0]));

        try
        {
            Method prepare = MediaRecorder.class.getDeclaredMethod("prepare");
            module.hook(prepare).intercept(chain ->
            {
                if (Config.getVoiceDspEnabled() && chain.getThisObject() instanceof MediaRecorder mr)
                {
                    MediaRecorderDspSession session = getMrSession(mr);
                    if (session != null && session.isEligible() && session.prepare())
                    {
                        return null;
                    }
                }
                return chain.proceed();
            });
        }
        catch (Throwable t) { Logger.e("VoiceDspHook: hook MediaRecorder.prepare failed", t); }

        try
        {
            Method start = MediaRecorder.class.getDeclaredMethod("start");
            module.hook(start).intercept(chain ->
            {
                if (chain.getThisObject() instanceof MediaRecorder mr)
                {
                    MediaRecorderDspSession session = getMrSession(mr);
                    if (session != null && session.isActive())
                    {
                        session.start();
                        return null;
                    }
                }
                return chain.proceed();
            });
        }
        catch (Throwable t) { Logger.e("VoiceDspHook: hook MediaRecorder.start failed", t); }

        try
        {
            Method pause = MediaRecorder.class.getDeclaredMethod("pause");
            module.hook(pause).intercept(chain ->
            {
                if (chain.getThisObject() instanceof MediaRecorder mr)
                {
                    MediaRecorderDspSession session = getMrSession(mr);
                    if (session != null && session.isActive())
                    {
                        session.pause();
                        return null;
                    }
                }
                return chain.proceed();
            });
        }
        catch (Throwable ignored) {}

        try
        {
            Method resume = MediaRecorder.class.getDeclaredMethod("resume");
            module.hook(resume).intercept(chain ->
            {
                if (chain.getThisObject() instanceof MediaRecorder mr)
                {
                    MediaRecorderDspSession session = getMrSession(mr);
                    if (session != null && session.isActive())
                    {
                        session.resume();
                        return null;
                    }
                }
                return chain.proceed();
            });
        }
        catch (Throwable ignored) {}

        try
        {
            Method getAmp = MediaRecorder.class.getDeclaredMethod("getMaxAmplitude");
            module.hook(getAmp).intercept(chain ->
            {
                if (chain.getThisObject() instanceof MediaRecorder mr)
                {
                    MediaRecorderDspSession session = getMrSession(mr);
                    if (session != null && session.isActive())
                    {
                        return session.getMaxAmplitude();
                    }
                }
                return chain.proceed();
            });
        }
        catch (Throwable ignored) {}

        try
        {
            Method stop = MediaRecorder.class.getDeclaredMethod("stop");
            module.hook(stop).intercept(chain ->
            {
                if (chain.getThisObject() instanceof MediaRecorder mr)
                {
                    MediaRecorderDspSession session = getMrSession(mr);
                    if (session != null && session.isActive())
                    {
                        session.stop();
                        return null;
                    }
                }
                return chain.proceed();
            });
        }
        catch (Throwable t) { Logger.e("VoiceDspHook: hook MediaRecorder.stop failed", t); }

        try
        {
            Method reset = MediaRecorder.class.getDeclaredMethod("reset");
            module.hook(reset).intercept(chain ->
            {
                if (chain.getThisObject() instanceof MediaRecorder mr)
                {
                    MediaRecorderDspSession session = getMrSession(mr);
                    if (session != null)
                    {
                        boolean wasActive = session.isActive();
                        session.reset();
                        if (wasActive) return null;
                    }
                }
                return chain.proceed();
            });
        }
        catch (Throwable ignored) {}

        try
        {
            Method release = MediaRecorder.class.getDeclaredMethod("release");
            module.hook(release).intercept(chain ->
            {
                if (chain.getThisObject() instanceof MediaRecorder mr)
                {
                    MediaRecorderDspSession session = removeMrSession(mr);
                    if (session != null)
                    {
                        session.release();
                    }
                }
                return chain.proceed();
            });
        }
        catch (Throwable ignored) {}
    }

    private interface MrConfigSetter
    {
        void apply(MediaRecorderDspSession session, Object[] args);
    }

    private void hookMrConfig(String methodName, Class<?>[] params, MrConfigSetter setter)
    {
        try
        {
            Method m = MediaRecorder.class.getDeclaredMethod(methodName, params);
            module.hook(m).intercept(chain ->
            {
                if (chain.getThisObject() instanceof MediaRecorder mr)
                {
                    try
                    {
                        setter.apply(getOrCreateMrSession(mr), chain.getArgs().toArray());
                    }
                    catch (Throwable ignored) {}
                }
                return chain.proceed();
            });
        }
        catch (Throwable t)
        {
            Logger.e("VoiceDspHook: hook MediaRecorder." + methodName + " failed", t);
        }
    }

    private void hookLifecycle()
    {
        try
        {
            Method start0 = AudioRecord.class.getDeclaredMethod("startRecording");
            module.hook(start0).intercept(chain ->
            {
                Object res = chain.proceed();
                if (chain.getThisObject() instanceof AudioRecord rec
                    && !MediaRecorderDspSession.isInternalAudioRecord(rec)
                    && Config.getVoiceDspEnabled())
                {
                    RecordDspState st = getOrCreateState(rec);
                    st.processor.reset();
                    st.processor.syncFromConfigIfNeeded();
                    st.applyHardwareFxIfNeeded(rec);
                }
                return res;
            });
        }
        catch (Throwable t)
        {
            Logger.e("VoiceDspHook: hook startRecording() failed", t);
        }

        try
        {
            Method start1 = AudioRecord.class.getDeclaredMethod("startRecording", MediaSyncEvent.class);
            module.hook(start1).intercept(chain ->
            {
                Object res = chain.proceed();
                if (chain.getThisObject() instanceof AudioRecord rec
                    && !MediaRecorderDspSession.isInternalAudioRecord(rec)
                    && Config.getVoiceDspEnabled())
                {
                    RecordDspState st = getOrCreateState(rec);
                    st.processor.reset();
                    st.processor.syncFromConfigIfNeeded();
                    st.applyHardwareFxIfNeeded(rec);
                }
                return res;
            });
        }
        catch (Throwable ignored) {}

        for (String name : new String[]{"stop", "release"})
        {
            try
            {
                Method m = AudioRecord.class.getDeclaredMethod(name);
                module.hook(m).intercept(chain ->
                {
                    if (chain.getThisObject() instanceof AudioRecord rec)
                    {
                        releaseState(rec);
                    }
                    return chain.proceed();
                });
            }
            catch (Throwable ignored) {}
        }
    }

    private void hookReadShort(Class<?>... params)
    {
        try
        {
            Method m = AudioRecord.class.getDeclaredMethod("read", params);
            module.hook(m).intercept(chain ->
            {
                Object res = chain.proceed();
                if (!Config.getVoiceDspEnabled()) return res;
                if (res instanceof Integer n && n > 0
                    && chain.getThisObject() instanceof AudioRecord rec
                    && !MediaRecorderDspSession.isInternalAudioRecord(rec)
                    && isPcm16(rec)
                    && chain.getArg(0) instanceof short[] buf)
                {
                    int off = (Integer) chain.getArg(1);
                    RecordDspState st = getOrCreateState(rec);
                    st.applyHardwareFxIfNeeded(rec);
                    st.processor.syncFromConfigIfNeeded();
                    st.processor.processPcm16(buf, off, n);
                }
                return res;
            });
        }
        catch (Throwable ignored) {}
    }

    private void hookReadByte(Class<?>... params)
    {
        try
        {
            Method m = AudioRecord.class.getDeclaredMethod("read", params);
            module.hook(m).intercept(chain ->
            {
                Object res = chain.proceed();
                if (!Config.getVoiceDspEnabled()) return res;
                if (res instanceof Integer n && n > 0
                    && chain.getThisObject() instanceof AudioRecord rec
                    && !MediaRecorderDspSession.isInternalAudioRecord(rec)
                    && isPcm16(rec)
                    && chain.getArg(0) instanceof byte[] buf)
                {
                    int off = (Integer) chain.getArg(1);
                    RecordDspState st = getOrCreateState(rec);
                    st.applyHardwareFxIfNeeded(rec);
                    st.processor.syncFromConfigIfNeeded();
                    st.processor.processPcm16LittleEndian(buf, off, n);
                }
                return res;
            });
        }
        catch (Throwable ignored) {}
    }

    private void hookReadByteBuffer(Class<?>... params)
    {
        try
        {
            Method m = AudioRecord.class.getDeclaredMethod("read", params);
            module.hook(m).intercept(chain ->
            {
                int startPos = 0;
                Object arg0 = chain.getArg(0);
                if (arg0 instanceof ByteBuffer bb)
                {
                    startPos = bb.position();
                }
                Object res = chain.proceed();
                if (!Config.getVoiceDspEnabled()) return res;
                if (res instanceof Integer n && n > 0
                    && chain.getThisObject() instanceof AudioRecord rec
                    && !MediaRecorderDspSession.isInternalAudioRecord(rec)
                    && isPcm16(rec)
                    && arg0 instanceof ByteBuffer bb)
                {
                    // Android's native_read_in_direct_buffer writes at offset 0 without advancing position;
                    // if a wrapper advanced position by n, process starting at startPos.
                    int writeOffset = (bb.position() == startPos + n) ? startPos : 0;
                    RecordDspState st = getOrCreateState(rec);
                    st.applyHardwareFxIfNeeded(rec);
                    st.processor.syncFromConfigIfNeeded();
                    st.processor.processPcm16ByteBuffer(bb, writeOffset, n);
                }
                return res;
            });
        }
        catch (Throwable ignored) {}
    }
}
