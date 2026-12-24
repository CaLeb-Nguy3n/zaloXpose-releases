package io.github.electroheavenvn.zaloxposed.utilities;

import android.annotation.SuppressLint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.AutomaticGainControl;
import android.media.audiofx.NoiseSuppressor;
import android.os.ParcelFileDescriptor;
import android.os.Process;

import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * In-process PCM16 -> VoiceDspProcessor -> MediaCodec(AAC) replacement session for
 * audio-only android.media.MediaRecorder calls (used by Zalo's voice-message recorders
 * which otherwise capture audio inside Android's mediaserver process, bypassing Java
 * AudioRecord hooks).
 *
 * Supports both MediaRecorder.OutputFormat.AAC_ADTS (6, Zalo's default voice message format)
 * and MediaRecorder.OutputFormat.MPEG_4 (2), pause/resume, and real-time getMaxAmplitude().
 */
public final class MediaRecorderDspSession
{
    private static final String MIME_AAC = "audio/mp4a-latm";
    private static final int OUTPUT_FORMAT_MPEG_4 = 2;
    private static final int OUTPUT_FORMAT_AAC_ADTS = 6;
    private static final int AUDIO_ENCODER_AAC = 3;

    private static final int[] ADTS_SAMPLE_RATES = {
        96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350
    };

    // Track our own AudioRecord instances so VoiceDspHook's AudioRecord.read() hooks skip them
    private static final Set<AudioRecord> internalAudioRecords =
        Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    public static boolean isInternalAudioRecord(AudioRecord rec)
    {
        return rec != null && internalAudioRecords.contains(rec);
    }

    public static int sampleRateToAdtsFreqIndex(int sampleRate)
    {
        for (int i = 0; i < ADTS_SAMPLE_RATES.length; i++)
        {
            if (ADTS_SAMPLE_RATES[i] == sampleRate) return i;
        }
        // Pick nearest standard ADTS rate
        int bestIdx = 8; // 16000 Hz default
        int bestDiff = Integer.MAX_VALUE;
        for (int i = 0; i < ADTS_SAMPLE_RATES.length; i++)
        {
            int diff = Math.abs(ADTS_SAMPLE_RATES[i] - sampleRate);
            if (diff < bestDiff)
            {
                bestDiff = diff;
                bestIdx = i;
            }
        }
        return bestIdx;
    }

    /**
     * Writes a standard 7-byte MPEG-4 ADTS header (protection_absent=1, AAC-LC) for an AAC frame.
     */
    public static void writeAdtsHeader(byte[] header, int aacPayloadLen, int sampleRate, int channels)
    {
        int packetLen = Math.max(7, aacPayloadLen + 7);
        int profile = 2; // AAC-LC
        int freqIdx = sampleRateToAdtsFreqIndex(sampleRate);
        int chanCfg = Math.max(1, Math.min(7, channels));

        header[0] = (byte) 0xFF;
        header[1] = (byte) 0xF9;
        header[2] = (byte) (((profile - 1) << 6) | (freqIdx << 2) | (chanCfg >> 2));
        header[3] = (byte) (((chanCfg & 3) << 6) | (packetLen >> 11));
        header[4] = (byte) ((packetLen & 0x7FF) >> 3);
        header[5] = (byte) (((packetLen & 7) << 5) | 0x1F);
        header[6] = (byte) 0xFC;
    }

    public static boolean isEligibleConfig(
        boolean audioSourceSet,
        boolean videoSourceSet,
        int outputFormat,
        int audioEncoder,
        boolean hasOutputTarget)
    {
        if (!audioSourceSet || videoSourceSet || !hasOutputTarget)
            return false;
        boolean fmtOk = (outputFormat == OUTPUT_FORMAT_AAC_ADTS
            || outputFormat == OUTPUT_FORMAT_MPEG_4
            || outputFormat == 0);
        boolean encOk = (audioEncoder == AUDIO_ENCODER_AAC || audioEncoder == 0);
        return fmtOk && encOk;
    }

    // Captured MediaRecorder configuration
    private boolean audioSourceSet = false;
    private boolean videoSourceSet = false;
    private int audioSource = MediaRecorder.AudioSource.MIC;
    private int outputFormat = OUTPUT_FORMAT_AAC_ADTS;
    private int audioEncoder = AUDIO_ENCODER_AAC;
    private int channels = 1;
    private int sampleRate = 16000;
    private int bitRate = 64000;
    private String outputPath = null;
    private FileDescriptor outputFd = null;

    // Live pipeline state
    private volatile boolean active = false;
    private volatile boolean running = false;
    private volatile boolean paused = false;
    private final AtomicInteger maxAmplitude = new AtomicInteger(0);

    private AudioRecord audioRecord = null;
    private MediaCodec codec = null;
    private MediaMuxer muxer = null;
    private int muxerTrackIndex = -1;
    private boolean muxerStarted = false;
    private ParcelFileDescriptor dupPfd = null;
    private OutputStream adtsOut = null;
    private VoiceDspProcessor processor = null;
    private NoiseSuppressor ns = null;
    private AcousticEchoCanceler aec = null;
    private AutomaticGainControl agc = null;
    private Thread workerThread = null;

    public void setAudioSource(int source)
    {
        this.audioSource = source;
        this.audioSourceSet = true;
    }

    public void setVideoSource()
    {
        this.videoSourceSet = true;
    }

    public void setOutputFormat(int fmt)
    {
        this.outputFormat = fmt;
    }

    public void setAudioEncoder(int enc)
    {
        this.audioEncoder = enc;
    }

    public void setAudioChannels(int ch)
    {
        if (ch >= 1 && ch <= 2) this.channels = ch;
    }

    public void setAudioSamplingRate(int sr)
    {
        if (sr >= 8000 && sr <= 48000) this.sampleRate = sr;
    }

    public void setAudioEncodingBitRate(int br)
    {
        if (br >= 16000 && br <= 320000) this.bitRate = br;
    }

    public void setOutputFilePath(String path)
    {
        this.outputPath = path;
        this.outputFd = null;
    }

    public void setOutputFile(File file)
    {
        this.outputPath = file != null ? file.getAbsolutePath() : null;
        this.outputFd = null;
    }

    public void setOutputFileDescriptor(FileDescriptor fd)
    {
        this.outputFd = fd;
        this.outputPath = null;
    }

    public boolean isActive()
    {
        return active;
    }

    public String debugSummary()
    {
        return "src=" + audioSourceSet + "(" + audioSource + "),vid=" + videoSourceSet
            + ",fmt=" + outputFormat + ",enc=" + audioEncoder
            + ",sr=" + sampleRate + ",ch=" + channels + ",br=" + bitRate
            + ",out=" + (outputFd != null ? "fd" : (outputPath != null ? "path" : "none"));
    }

    public boolean isEligible()
    {
        return isEligibleConfig(audioSourceSet, videoSourceSet, outputFormat, audioEncoder,
            (outputPath != null && !outputPath.isEmpty()) || outputFd != null);
    }

    @SuppressLint("MissingPermission")
    public boolean prepare()
    {
        releaseResources();
        if (!isEligible()) return false;

        int sr = (sampleRate >= 8000 && sampleRate <= 48000) ? sampleRate : 16000;
        int ch = (channels == 2) ? 2 : 1;
        int br = Math.max(32000, bitRate);
        int channelMask = (ch == 2) ? AudioFormat.CHANNEL_IN_STEREO : AudioFormat.CHANNEL_IN_MONO;

        try
        {
            int minBuf = AudioRecord.getMinBufferSize(sr, channelMask, AudioFormat.ENCODING_PCM_16BIT);
            if (minBuf <= 0) minBuf = sr * ch * 2 / 5;
            int bufSize = Math.max(minBuf * 2, 1024 * ch * 2 * 4);

            int effectiveSource = audioSource;
            if (Config.getVoiceDspNukeEnabled()
                && (effectiveSource == MediaRecorder.AudioSource.VOICE_COMMUNICATION
                    || effectiveSource == MediaRecorder.AudioSource.VOICE_RECOGNITION))
            {
                // Avoid OEM mandatory hardware NS/AGC on VOICE_COMMUNICATION during Nuke Loud Mic
                effectiveSource = MediaRecorder.AudioSource.MIC;
            }
            AudioRecord rec = new AudioRecord(effectiveSource, sr, channelMask, AudioFormat.ENCODING_PCM_16BIT, bufSize);
            if (rec.getState() != AudioRecord.STATE_INITIALIZED && effectiveSource != audioSource)
            {
                try { rec.release(); } catch (Throwable ignored) {}
                rec = new AudioRecord(audioSource, sr, channelMask, AudioFormat.ENCODING_PCM_16BIT, bufSize);
            }
            if (rec.getState() != AudioRecord.STATE_INITIALIZED)
            {
                try { rec.release(); } catch (Throwable ignored) {}
                return false;
            }
            internalAudioRecords.add(rec);
            this.audioRecord = rec;

            MediaFormat fmt = MediaFormat.createAudioFormat(MIME_AAC, sr, ch);
            fmt.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            fmt.setInteger(MediaFormat.KEY_BIT_RATE, br);
            fmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, Math.max(16384, 1024 * ch * 2 * 2));

            MediaCodec enc = MediaCodec.createEncoderByType(MIME_AAC);
            enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            this.codec = enc;

            if (outputFormat == OUTPUT_FORMAT_MPEG_4)
            {
                if (outputFd != null)
                {
                    this.dupPfd = ParcelFileDescriptor.dup(outputFd);
                    this.muxer = new MediaMuxer(dupPfd.getFileDescriptor(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
                }
                else
                {
                    this.muxer = new MediaMuxer(outputPath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
                }
            }
            else
            {
                if (outputFd != null)
                {
                    this.dupPfd = ParcelFileDescriptor.dup(outputFd);
                    this.adtsOut = new ParcelFileDescriptor.AutoCloseOutputStream(dupPfd);
                }
                else
                {
                    this.adtsOut = new FileOutputStream(outputPath, false);
                }
            }

            this.processor = new VoiceDspProcessor(sr, ch);
            this.processor.syncFromConfigIfNeeded();
            applyHardwareFx(rec);

            this.sampleRate = sr;
            this.channels = ch;
            this.active = true;
            this.paused = false;
            this.maxAmplitude.set(0);
            Logger.i("MediaRecorderDspSession prepared (fmt=" + outputFormat + ", sr=" + sr + ", ch=" + ch + ", br=" + br + ")");
            return true;
        }
        catch (Throwable t)
        {
            Logger.e("MediaRecorderDspSession.prepare failed; falling back to native MediaRecorder", t);
            releaseResources();
            return false;
        }
    }

    public void start()
    {
        if (!active || running || audioRecord == null || codec == null) return;
        running = true;
        paused = false;
        codec.start();
        audioRecord.startRecording();

        Thread t = new Thread(this::recordLoop, "zxp-mr-dsp");
        t.setDaemon(true);
        workerThread = t;
        t.start();
    }

    public void pause()
    {
        if (active) paused = true;
    }

    public void resume()
    {
        if (active) paused = false;
    }

    public int getMaxAmplitude()
    {
        return maxAmplitude.getAndSet(0);
    }

    public void stop()
    {
        if (!active) return;
        running = false;
        paused = false;
        AudioRecord rec = audioRecord;
        if (rec != null)
        {
            try { rec.stop(); } catch (Throwable ignored) {}
        }
        Thread t = workerThread;
        workerThread = null;
        if (t != null && t != Thread.currentThread())
        {
            try { t.join(1800L); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
        }
        releaseResources();
    }

    public void reset()
    {
        stop();
        audioSourceSet = false;
        videoSourceSet = false;
        audioSource = MediaRecorder.AudioSource.MIC;
        outputFormat = OUTPUT_FORMAT_AAC_ADTS;
        audioEncoder = AUDIO_ENCODER_AAC;
        channels = 1;
        sampleRate = 16000;
        bitRate = 64000;
        outputPath = null;
        outputFd = null;
    }

    public void release()
    {
        stop();
    }

    private void recordLoop()
    {
        try { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO); } catch (Throwable ignored) {}

        final int ch = channels;
        final int sr = sampleRate;
        final int frameSamples = 1024 * ch;
        final short[] pcm = new short[frameSamples];
        final byte[] leBytes = new byte[frameSamples * 2];
        final byte[] adtsHeader = new byte[7];
        final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        long totalFrames = 0L;

        try
        {
            while (running)
            {
                AudioRecord rec = audioRecord;
                if (rec == null) break;
                int read = rec.read(pcm, 0, frameSamples);
                if (read <= 0)
                {
                    if (!running) break;
                    continue;
                }
                if (paused)
                {
                    continue;
                }

                VoiceDspProcessor proc = processor;
                if (proc != null)
                {
                    proc.syncFromConfigIfNeeded();
                    proc.processPcm16(pcm, 0, read);
                }

                int peak = 0;
                for (int i = 0; i < read; i++)
                {
                    int s = pcm[i];
                    int a = (s == Short.MIN_VALUE) ? 32767 : Math.abs(s);
                    if (a > peak) peak = a;
                    leBytes[i * 2] = (byte) (s & 0xFF);
                    leBytes[i * 2 + 1] = (byte) ((s >> 8) & 0xFF);
                }
                int curPeak = maxAmplitude.get();
                if (peak > curPeak) maxAmplitude.compareAndSet(curPeak, peak);

                int byteLen = read * 2;
                long ptsUs = (totalFrames * 1_000_000L) / Math.max(1, sr);
                totalFrames += (read / Math.max(1, ch));

                queuePcmToCodec(leBytes, byteLen, ptsUs, 0, info, adtsHeader);
                drainCodec(info, adtsHeader, false);
            }

            // Signal End-Of-Stream and drain all remaining AAC frames cleanly before stop() returns
            queuePcmToCodec(leBytes, 0, (totalFrames * 1_000_000L) / Math.max(1, sr),
                MediaCodec.BUFFER_FLAG_END_OF_STREAM, info, adtsHeader);
            drainCodec(info, adtsHeader, true);
            Logger.i("MediaRecorderDspSession completed (pcmFrames=" + totalFrames + ")");
        }
        catch (Throwable t)
        {
            Logger.e("MediaRecorderDspSession.recordLoop error", t);
        }
        finally
        {
            flushOutputLocked();
        }
    }

    private void queuePcmToCodec(byte[] data, int len, long basePtsUs, int flags,
        MediaCodec.BufferInfo drainInfo, byte[] adtsHeader)
    {
        MediaCodec enc = codec;
        if (enc == null) return;
        final int bytesPerFrame = Math.max(1, channels) * 2;
        final int sr = Math.max(1, sampleRate);
        int offset = 0;
        long deadlineNs = System.nanoTime() + 400_000_000L;
        do
        {
            int inIdx = enc.dequeueInputBuffer(15_000L);
            if (inIdx < 0)
            {
                // Drain encoder outputs to free input buffers and prevent EOS spinlock
                drainCodec(drainInfo, adtsHeader, false);
                if (flags == 0 || System.nanoTime() >= deadlineNs) return;
                continue;
            }
            ByteBuffer inBuf = enc.getInputBuffer(inIdx);
            if (inBuf == null)
            {
                enc.queueInputBuffer(inIdx, 0, 0, basePtsUs, flags);
                return;
            }
            inBuf.clear();
            long chunkPtsUs = basePtsUs + ((long) (offset / bytesPerFrame) * 1_000_000L) / sr;
            int chunk = Math.min(len - offset, inBuf.remaining());
            if (chunk > 0)
            {
                inBuf.put(data, offset, chunk);
                offset += chunk;
            }
            int qFlags = (offset >= len) ? flags : 0;
            enc.queueInputBuffer(inIdx, 0, chunk, chunkPtsUs, qFlags);
        }
        while (offset < len);
    }

    private void drainCodec(MediaCodec.BufferInfo info, byte[] adtsHeader, boolean waitForEos)
    {
        MediaCodec enc = codec;
        if (enc == null) return;
        long deadlineNs = System.nanoTime() + 450_000_000L;
        while (true)
        {
            int outIdx = enc.dequeueOutputBuffer(info, waitForEos ? 15_000L : 0L);
            if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER)
            {
                if (!waitForEos || System.nanoTime() >= deadlineNs) break;
                continue;
            }
            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED)
            {
                if (muxer != null && !muxerStarted)
                {
                    muxerTrackIndex = muxer.addTrack(enc.getOutputFormat());
                    muxer.start();
                    muxerStarted = true;
                }
                continue;
            }
            if (outIdx < 0) continue;

            try
            {
                ByteBuffer outBuf = enc.getOutputBuffer(outIdx);
                boolean isConfig = (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
                if (outBuf != null && info.size > 0 && !isConfig)
                {
                    outBuf.position(info.offset);
                    outBuf.limit(info.offset + info.size);
                    if (muxer != null)
                    {
                        if (muxerStarted && muxerTrackIndex >= 0)
                        {
                            muxer.writeSampleData(muxerTrackIndex, outBuf, info);
                        }
                    }
                    else if (adtsOut != null)
                    {
                        writeAdtsHeader(adtsHeader, info.size, sampleRate, channels);
                        byte[] payload = new byte[info.size];
                        outBuf.get(payload);
                        adtsOut.write(adtsHeader, 0, 7);
                        adtsOut.write(payload);
                    }
                }
            }
            catch (Throwable t)
            {
                Logger.e("MediaRecorderDspSession output write failed", t);
                break;
            }
            finally
            {
                enc.releaseOutputBuffer(outIdx, false);
            }

            if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0)
            {
                break;
            }
        }
    }

    private void applyHardwareFx(AudioRecord rec)
    {
        try
        {
            int sessionId = rec.getAudioSessionId();
            if (sessionId <= 0) return;
            boolean nuke = Config.getVoiceDspNukeEnabled();
            if (!nuke && Config.getVoiceDspHwNs() && NoiseSuppressor.isAvailable())
            {
                ns = NoiseSuppressor.create(sessionId);
                if (ns != null) ns.setEnabled(true);
            }
            if (!nuke && Config.getVoiceDspHwAec() && AcousticEchoCanceler.isAvailable())
            {
                aec = AcousticEchoCanceler.create(sessionId);
                if (aec != null) aec.setEnabled(true);
            }
            if (!nuke && Config.getVoiceDspHwAgc() && AutomaticGainControl.isAvailable())
            {
                agc = AutomaticGainControl.create(sessionId);
                if (agc != null) agc.setEnabled(true);
            }
        }
        catch (Throwable ignored) {}
    }

    private synchronized void flushOutputLocked()
    {
        if (adtsOut != null)
        {
            try { adtsOut.flush(); } catch (Throwable ignored) {}
            try { adtsOut.close(); } catch (Throwable ignored) {}
            adtsOut = null;
        }
        if (muxer != null)
        {
            if (muxerStarted)
            {
                try { muxer.stop(); } catch (Throwable ignored) {}
                muxerStarted = false;
            }
            try { muxer.release(); } catch (Throwable ignored) {}
            muxer = null;
            muxerTrackIndex = -1;
        }
        if (dupPfd != null)
        {
            try { dupPfd.close(); } catch (Throwable ignored) {}
            dupPfd = null;
        }
    }

    private synchronized void releaseResources()
    {
        active = false;
        running = false;
        paused = false;

        if (ns != null) { try { ns.release(); } catch (Throwable ignored) {} ns = null; }
        if (aec != null) { try { aec.release(); } catch (Throwable ignored) {} aec = null; }
        if (agc != null) { try { agc.release(); } catch (Throwable ignored) {} agc = null; }

        if (audioRecord != null)
        {
            internalAudioRecords.remove(audioRecord);
            try { audioRecord.release(); } catch (Throwable ignored) {}
            audioRecord = null;
        }
        if (codec != null)
        {
            try { codec.stop(); } catch (Throwable ignored) {}
            try { codec.release(); } catch (Throwable ignored) {}
            codec = null;
        }
        flushOutputLocked();
        processor = null;
    }
}
