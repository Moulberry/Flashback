/*
 * Copyright (C) 2009-2025 Samuel Audet
 *
 * Licensed either under the Apache License, Version 2.0, or (at your option)
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation (subject to the "Classpath" exception),
 * either version 2, or any later version (collectively, the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *     http://www.gnu.org/licenses/
 *     http://www.gnu.org/software/classpath/license.html
 *
 * or as provided in the LICENSE.txt file that accompanied this code.
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 *
 * Based on the output-example.c file included in FFmpeg 0.6.5
 * as well as on the decoding_encoding.c file included in FFmpeg 0.11.1,
 * and on the encode_video.c file included in FFmpeg 4.4,
 * which are covered by the following copyright notice:
 *
 * Libavformat API example: Output a media file in any supported
 * libavformat format. The default codecs are used.
 *
 * Copyright (c) 2001,2003 Fabrice Bellard
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL
 * THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
 * THE SOFTWARE.
 */

package com.moulberry.flashback.exporting;

import java.io.IOException;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.DoubleBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.charset.Charset;
import java.util.HashMap;
import java.util.Map;
import java.util.Map.Entry;
import org.bytedeco.javacpp.BytePointer;
import org.bytedeco.javacpp.DoublePointer;
import org.bytedeco.javacpp.FloatPointer;
import org.bytedeco.javacpp.IntPointer;
import org.bytedeco.javacpp.Loader;
import org.bytedeco.javacpp.Pointer;
import org.bytedeco.javacpp.PointerScope;
import org.bytedeco.javacpp.PointerPointer;
import org.bytedeco.javacpp.ShortPointer;

import org.bytedeco.ffmpeg.avcodec.*;
import org.bytedeco.ffmpeg.avformat.*;
import org.bytedeco.ffmpeg.avutil.*;
import org.bytedeco.ffmpeg.swresample.*;
import org.bytedeco.ffmpeg.swscale.*;
import org.bytedeco.javacv.FFmpegLogCallback;

import static org.bytedeco.ffmpeg.global.avcodec.*;
import static org.bytedeco.ffmpeg.global.avformat.*;
import static org.bytedeco.ffmpeg.global.avutil.*;
import static org.bytedeco.ffmpeg.global.swresample.*;
import static org.bytedeco.ffmpeg.global.swscale.*;

/**
 *
 * @author Samuel Audet
 */
public class FlashbackFFmpegFrameRecorder {

    public static class Exception extends IOException {
        public Exception(String message) { super(message); }
        public Exception(String message, Throwable cause) { super(message, cause); }
    }

    private static FlashbackFFmpegFrameRecorder.Exception loadingException = null;
    public static void tryLoad() throws FlashbackFFmpegFrameRecorder.Exception {
        if (loadingException != null) {
            throw loadingException;
        } else {
            try {
                Loader.load(org.bytedeco.ffmpeg.global.avutil.class);
                Loader.load(org.bytedeco.ffmpeg.global.swresample.class);
                Loader.load(org.bytedeco.ffmpeg.global.avcodec.class);
                Loader.load(org.bytedeco.ffmpeg.global.avformat.class);
                Loader.load(org.bytedeco.ffmpeg.global.swscale.class);

                av_jni_set_java_vm(Loader.getJavaVM(), null);
            } catch (Throwable t) {
                if (t instanceof FlashbackFFmpegFrameRecorder.Exception) {
                    throw loadingException = (FlashbackFFmpegFrameRecorder.Exception)t;
                } else {
                    throw loadingException = new FlashbackFFmpegFrameRecorder.Exception("Failed to load " + FlashbackFFmpegFrameRecorder.class, t);
                }
            }
        }
    }

    static {
        try {
            tryLoad();
        } catch (FlashbackFFmpegFrameRecorder.Exception ignored) { }
    }

    private String format, videoCodecName;
    private int imageWidth, imageHeight, audioChannels;
    private int pixelFormat, videoCodec, videoBitrate, gopSize = -1, videoProfile = -1;
    private double frameRate, videoQuality = -1;
    private int sampleFormat, audioCodec, audioBitrate, sampleRate;
    private int swscaleColourSpace = 0;
    private double audioQuality = -1;
    private Charset charset = Charset.defaultCharset();
    private Map<String, String> options = new HashMap<>();
    private Map<String, String> videoOptions = new HashMap<>();
    private Map<String, String> audioOptions = new HashMap<>();
    private Map<String, String> metadata = new HashMap<>();
    private Map<String, String> videoMetadata = new HashMap<>();
    private Map<String, String> audioMetadata = new HashMap<>();
    private Map<String, Buffer> videoSideData = new HashMap<>();
    private Map<String, Buffer> audioSideData = new HashMap<>();
    private int maxBFrames = -1;
    private int trellis = -1;
    private int maxDelay = -1;

    public FlashbackFFmpegFrameRecorder(String filename, int imageWidth, int imageHeight, int audioChannels) {
        this.filename      = filename;
        this.imageWidth    = imageWidth;
        this.imageHeight   = imageHeight;
        this.audioChannels = audioChannels;

        this.pixelFormat   = AV_PIX_FMT_NONE;
        this.videoCodec    = AV_CODEC_ID_NONE;
        this.videoBitrate  = 400000;
        this.frameRate     = 30;

        this.sampleFormat  = AV_SAMPLE_FMT_NONE;
        this.audioCodec    = AV_CODEC_ID_NONE;
        this.audioBitrate  = 64000;
        this.sampleRate    = 44100;
    }

    public void setMetadata(String key, String value) {
        this.metadata.put(key, value);
    }

    public void setMuxerOption(String key, String value) {
        this.options.put(key, value);
    }

    public void setVideoOption(String key, String value) {
        this.videoOptions.put(key, value);
    }

    public void setAudioOption(String key, String value) {
        this.audioOptions.put(key, value);
    }

    public void release() throws FlashbackFFmpegFrameRecorder.Exception {
        synchronized (org.bytedeco.ffmpeg.global.avcodec.class) {
            releaseUnsafe();
        }
    }
    public synchronized void releaseUnsafe() {
        started = false;

        if (plane_ptr != null && plane_ptr2 != null) {
            plane_ptr.releaseReference();
            plane_ptr2.releaseReference();
            plane_ptr = plane_ptr2 = null;
        }

        if (video_pkt != null && audio_pkt != null) {
            video_pkt.releaseReference();
            audio_pkt.releaseReference();
            video_pkt = audio_pkt = null;
        }

        if (default_layout != null) {
            default_layout.releaseReference();
            default_layout = null;
        }

        /* close each codec */
        if (video_c != null) {
            avcodec_free_context(video_c);
            video_c = null;
        }
        if (audio_c != null) {
            avcodec_free_context(audio_c);
            audio_c = null;
        }
        if (picture != null) {
            av_frame_free(picture);
            picture = null;
        }
        if (frame != null) {
            av_frame_free(frame);
            frame = null;
        }
        if (samples_in != null) {
            for (int i = 0; i < samples_in.length; i++) {
                if (samples_in[i] != null) {
                    samples_in[i].releaseReference();
                }
            }
            samples_in = null;
        }
        if (samples_out != null) {
            for (int i = 0; i < samples_out.length; i++) {
                av_free(samples_out[i].position(0));
            }
            samples_out = null;
        }
        if (audio_outbuf != null) {
            av_free(audio_outbuf);
            audio_outbuf = null;
        }
        if (video_st != null && video_st.metadata() != null) {
            av_dict_free(video_st.metadata());
            video_st.metadata(null);
        }
        if (audio_st != null && audio_st.metadata() != null) {
            av_dict_free(audio_st.metadata());
            audio_st.metadata(null);
        }
        video_st = null;
        audio_st = null;
        filename = null;

        if (oc != null && !oc.isNull()) {
            if ((oformat.flags() & AVFMT_NOFILE) == 0) {
                /* close the output file */
                avio_close(oc.pb());
            }

            /* free the streams */
            avformat_free_context(oc);
            oc = null;
        }

        if (samples_convert_ctx != null) {
            swr_free(samples_convert_ctx);
            samples_convert_ctx.releaseReference();
            samples_convert_ctx = null;
        }

        Pointer.trimMemory();
    }

    private String filename;
    private AVFrame picture;
    private AVFrame frame;
    private Pointer[] samples_in;
    private BytePointer[] samples_out;
    private BytePointer audio_outbuf;
    private int audio_outbuf_size;
    private int audio_input_frame_size;
    private AVOutputFormat oformat;
    private AVFormatContext oc;
    private AVCodec video_codec, audio_codec;
    private AVCodecContext video_c, audio_c;
    private AVStream video_st, audio_st;
    private SwrContext samples_convert_ctx;
    private int samples_channels, samples_format, samples_rate;
    private PointerPointer plane_ptr, plane_ptr2;
    private AVPacket video_pkt, audio_pkt;
    private boolean wrote_samples = false;
    private AVChannelLayout default_layout;

    private volatile boolean started = false;

    public void setFormat(String format) {
        this.format = format;
    }

    public void setPixelFormat(int pixelFormat) {
        this.pixelFormat = pixelFormat;
    }

    public void setVideoCodec(int videoCodec) {
        this.videoCodec = videoCodec;
    }

    public void setVideoCodecName(String videoCodecName) {
        this.videoCodecName = videoCodecName;
    }

    public void setVideoBitrate(int videoBitrate) {
        this.videoBitrate = videoBitrate;
    }

    public void setGopSize(int gopSize) {
        this.gopSize = gopSize;
    }

    public void setFrameRate(double frameRate) {
        this.frameRate = frameRate;
    }

    public void setSampleFormat(int sampleFormat) {
        this.sampleFormat = sampleFormat;
    }

    public void setAudioCodec(int audioCodec) {
        this.audioCodec = audioCodec;
    }

    public void setAudioBitrate(int audioBitrate) {
        this.audioBitrate = audioBitrate;
    }

    public void setSampleRate(int sampleRate) {
        this.sampleRate = sampleRate;
    }

    public void setSwscaleColourSpace(int swscaleColourSpace) {
        this.swscaleColourSpace = swscaleColourSpace;
    }

    public void start() throws FlashbackFFmpegFrameRecorder.Exception {
        synchronized (org.bytedeco.ffmpeg.global.avcodec.class) {
            startUnsafe();
        }
    }

    public synchronized void startUnsafe() throws FlashbackFFmpegFrameRecorder.Exception {
        try (PointerScope scope = new PointerScope()) {
            if (oc != null && !oc.isNull()) {
                throw new FlashbackFFmpegFrameRecorder.Exception("start() has already been called: Call stop() before calling start() again.");
            }

            int ret;
            picture = null;
            frame = null;
            audio_outbuf = null;
            oc = new AVFormatContext(null);
            video_c = null;
            audio_c = null;
            video_st = null;
            audio_st = null;
            plane_ptr  = new PointerPointer(AVFrame.AV_NUM_DATA_POINTERS).retainReference();
            plane_ptr2 = new PointerPointer(AVFrame.AV_NUM_DATA_POINTERS).retainReference();
            video_pkt = new AVPacket().retainReference();
            audio_pkt = new AVPacket().retainReference();
            wrote_samples = false;
            default_layout = new AVChannelLayout().retainReference();

            // autodetect the output format from the name
            String format_name = format == null || format.isEmpty() ? null : format;
            if ((oformat = av_guess_format(format_name, filename, null)) == null) {
                throw new FlashbackFFmpegFrameRecorder.Exception("av_guess_format() error: Could not guess output format for \"" + filename + "\" and " + format + " format.");
            }
            format_name = oformat.name().getString();

            // allocate the output media context
            if (avformat_alloc_output_context2(oc, null, format_name, filename) < 0) {
                throw new FlashbackFFmpegFrameRecorder.Exception("avformat_alloc_context2() error:\tCould not allocate format context");
            }

            oc.oformat(oformat);
            oc.url(new BytePointer(av_calloc(filename.getBytes().length + 1, 1)).putString(filename));
            oc.max_delay(maxDelay);

            // add the audio and video streams using the format codecs and initialize the codecs
            if (imageWidth > 0 && imageHeight > 0) {
                if (videoCodec == AV_CODEC_ID_NONE) {
                    videoCodec = oformat.video_codec();
                }

                // find the video encoder
                if ((video_codec = avcodec_find_encoder_by_name(videoCodecName)) == null &&
                    (video_codec = avcodec_find_encoder(videoCodec)) == null) {
                    releaseUnsafe();
                    throw new FlashbackFFmpegFrameRecorder.Exception("avcodec_find_encoder() error: Video codec not found.");
                }

                AVRational frame_rate = av_d2q(frameRate, 1001000);
                AVRational supported_framerates = video_codec.supported_framerates();
                if (supported_framerates != null) {
                    int idx = av_find_nearest_q_idx(frame_rate, supported_framerates);
                    frame_rate = supported_framerates.position(idx);
                }

                /* add a video output stream */
                if ((video_st = avformat_new_stream(oc, null)) == null) {
                    releaseUnsafe();
                    throw new FlashbackFFmpegFrameRecorder.Exception("avformat_new_stream() error: Could not allocate video stream.");
                }

                if ((video_c = avcodec_alloc_context3(video_codec)) == null) {
                    releaseUnsafe();
                    throw new FlashbackFFmpegFrameRecorder.Exception("avcodec_alloc_context3() error: Could not allocate video encoding context.");
                }

                video_c.codec_id(video_codec.id());
                video_c.codec_type(AVMEDIA_TYPE_VIDEO);

                // put sample parameters
                video_c.bit_rate(videoBitrate);
                if (imageWidth % 2 != 0 || imageHeight % 2 != 0) {
                    throw new FlashbackFFmpegFrameRecorder.Exception("image dimensions must be a multiple of 2");
                }
                video_c.width(imageWidth);
                video_c.height(imageHeight);
            /* time base: this is the fundamental unit of time (in seconds) in terms
               of which frame timestamps are represented. for fixed-fps content,
               timebase should be 1/framerate and timestamp increments should be
               identically 1. */
                AVRational time_base = av_inv_q(frame_rate);
                video_c.time_base(time_base);
                video_st.time_base(time_base);
                video_st.avg_frame_rate(frame_rate);
                if (gopSize >= 0) {
                    video_c.gop_size(gopSize); /* emit one intra frame every gopSize frames at most */
                }
                if (videoProfile >= 0) {
                    video_c.profile(videoProfile);
                }
                if (videoQuality >= 0) {
                    video_c.flags(video_c.flags() | AV_CODEC_FLAG_QSCALE);
                    video_c.global_quality((int)Math.round(FF_QP2LAMBDA * videoQuality));
                }

                if (pixelFormat != AV_PIX_FMT_NONE) {
                    video_c.pix_fmt(pixelFormat);
                } else if (video_c.codec_id() == AV_CODEC_ID_RAWVIDEO || video_c.codec_id() == AV_CODEC_ID_PNG ||
                    video_c.codec_id() == AV_CODEC_ID_HUFFYUV  || video_c.codec_id() == AV_CODEC_ID_FFV1) {
                    video_c.pix_fmt(AV_PIX_FMT_RGB32);   // appropriate for common lossless formats
                } else if (video_c.codec_id() == AV_CODEC_ID_JPEGLS) {
                    video_c.pix_fmt(AV_PIX_FMT_BGR24);
                } else if (video_c.codec_id() == AV_CODEC_ID_MJPEG || video_c.codec_id() == AV_CODEC_ID_MJPEGB) {
                    video_c.pix_fmt(AV_PIX_FMT_YUVJ420P);
                } else {
                    video_c.pix_fmt(AV_PIX_FMT_YUV420P); // lossy, but works with about everything
                }

                if (video_c.codec_id() == AV_CODEC_ID_H263) {
                    // H.263 does not support any other resolution than the following
                    if (imageWidth <= 128 && imageHeight <= 96) {
                        video_c.width(128).height(96);
                    } else if (imageWidth <= 176 && imageHeight <= 144) {
                        video_c.width(176).height(144);
                    } else if (imageWidth <= 352 && imageHeight <= 288) {
                        video_c.width(352).height(288);
                    } else if (imageWidth <= 704 && imageHeight <= 576) {
                        video_c.width(704).height(576);
                    } else {
                        video_c.width(1408).height(1152);
                    }
                } else if (video_c.codec_id() == AV_CODEC_ID_H264) {
                    // default to constrained baseline to produce content that plays back on anything,
                    // without any significant tradeoffs for most use cases
                    if (videoProfile < 0) {
                        video_c.profile(AV_PROFILE_H264_CONSTRAINED_BASELINE);
                    }
                }

                // some formats want stream headers to be separate
                if ((oformat.flags() & AVFMT_GLOBALHEADER) != 0) {
                    video_c.flags(video_c.flags() | AV_CODEC_FLAG_GLOBAL_HEADER);
                }

                if ((video_codec.capabilities() & AV_CODEC_CAP_EXPERIMENTAL) != 0) {
                    video_c.strict_std_compliance(FF_COMPLIANCE_EXPERIMENTAL);
                }

                if (maxBFrames >= 0) {
                    video_c.max_b_frames(maxBFrames);
                    video_c.has_b_frames(maxBFrames == 0 ? 0 : 1);
                }

                if (trellis >= 0) {
                    video_c.trellis(trellis);
                }

                if (this.swscaleColourSpace == SWS_CS_ITU709) {
                    video_c.colorspace(AVCOL_SPC_BT709);
                    video_c.color_primaries(AVCOL_PRI_BT709);
                    video_c.color_trc(AVCOL_TRC_BT709); // AVCOL_TRC_IEC61966_2_1 would be more accurate, but BT709 is close enough and more widely supported
                    video_c.color_range(AVCOL_RANGE_MPEG);
                } else if (this.swscaleColourSpace == SWS_CS_ITU601) {
                    video_c.colorspace(AVCOL_SPC_SMPTE170M);
                    video_c.color_primaries(AVCOL_PRI_BT709); // We use BT709 because the primaries are still sRGB
                    video_c.color_trc(AVCOL_TRC_BT709); // AVCOL_TRC_IEC61966_2_1 would be more accurate, but BT709 is close enough and more widely supported
                    video_c.color_range(AVCOL_RANGE_MPEG);
                } else if (this.swscaleColourSpace != 0) {
                    System.err.println("Unrecognized colour space value: " + this.swscaleColourSpace);
                }
            }

            /*
             * add an audio output stream
             */
            if (audioChannels > 0 && audioBitrate > 0 && sampleRate > 0) {
                if (audioCodec == AV_CODEC_ID_NONE) {
                    audioCodec = oformat.audio_codec();
                }

                // find the audio encoder
                if ((audio_codec = avcodec_find_encoder(audioCodec)) == null) {
                    releaseUnsafe();
                    throw new FlashbackFFmpegFrameRecorder.Exception("avcodec_find_encoder() error: Audio codec not found.");
                }

                AVRational sample_rate = av_d2q(sampleRate, 1001000);

                if ((audio_st = avformat_new_stream(oc, null)) == null) {
                    releaseUnsafe();
                    throw new FlashbackFFmpegFrameRecorder.Exception("avformat_new_stream() error: Could not allocate audio stream.");
                }

                if ((audio_c = avcodec_alloc_context3(audio_codec)) == null) {
                    releaseUnsafe();
                    throw new FlashbackFFmpegFrameRecorder.Exception("avcodec_alloc_context3() error: Could not allocate audio encoding context.");
                }

                audio_c.codec_id(audio_codec.id());
                audio_c.codec_type(AVMEDIA_TYPE_AUDIO);

                /* put sample parameters */
                audio_c.bit_rate(audioBitrate);
                audio_c.sample_rate(sampleRate);
                av_channel_layout_default(default_layout, audioChannels);
                audio_c.ch_layout(default_layout);
                if (sampleFormat != AV_SAMPLE_FMT_NONE) {
                    audio_c.sample_fmt(sampleFormat);
                } else {
                    // use AV_SAMPLE_FMT_S16 by default, if available
                    audio_c.sample_fmt(AV_SAMPLE_FMT_FLTP);
                    IntPointer formats = audio_c.codec().sample_fmts();
                    for (int i = 0; formats.get(i) != -1; i++) {
                        if (formats.get(i) == AV_SAMPLE_FMT_S16) {
                            audio_c.sample_fmt(AV_SAMPLE_FMT_S16);
                            break;
                        }
                    }
                }
                AVRational time_base = av_inv_q(sample_rate);
                audio_c.time_base(time_base);
                audio_st.time_base(time_base);
//            audio_st.codec().time_base(time_base); // "deprecated", but this is actually required
                switch (audio_c.sample_fmt()) {
                    case AV_SAMPLE_FMT_U8:
                    case AV_SAMPLE_FMT_U8P:  audio_c.bits_per_raw_sample(8);  break;
                    case AV_SAMPLE_FMT_S16:
                    case AV_SAMPLE_FMT_S16P: audio_c.bits_per_raw_sample(16); break;
                    case AV_SAMPLE_FMT_S32:
                    case AV_SAMPLE_FMT_S32P: audio_c.bits_per_raw_sample(32); break;
                    case AV_SAMPLE_FMT_FLT:
                    case AV_SAMPLE_FMT_FLTP: audio_c.bits_per_raw_sample(32); break;
                    case AV_SAMPLE_FMT_DBL:
                    case AV_SAMPLE_FMT_DBLP: audio_c.bits_per_raw_sample(64); break;
                    default: assert false;
                }
                if (audioQuality >= 0) {
                    audio_c.flags(audio_c.flags() | AV_CODEC_FLAG_QSCALE);
                    audio_c.global_quality((int)Math.round(FF_QP2LAMBDA * audioQuality));
                }

                // some formats want stream headers to be separate
                if ((oformat.flags() & AVFMT_GLOBALHEADER) != 0) {
                    audio_c.flags(audio_c.flags() | AV_CODEC_FLAG_GLOBAL_HEADER);
                }

                if ((audio_codec.capabilities() & AV_CODEC_CAP_EXPERIMENTAL) != 0) {
                    audio_c.strict_std_compliance(FF_COMPLIANCE_EXPERIMENTAL);
                }
            }

        /* now that all the parameters are set, we can open the audio and
           video codecs and allocate the necessary encode buffers */
            if (video_st != null) {
                AVDictionary options = new AVDictionary(null);
                if (videoQuality >= 0) {
                    av_dict_set(options, "crf", "" + videoQuality, 0);
                }
                for (Entry<String, String> e : videoOptions.entrySet()) {
                    av_dict_set(options, e.getKey(), e.getValue(), 0);
                }

                // Enable multithreading when available
                video_c.thread_count(0);

                /* open the codec */
                if ((ret = avcodec_open2(video_c, video_codec, options)) < 0) {
                    releaseUnsafe();
                    av_dict_free(options);
                    throw new FlashbackFFmpegFrameRecorder.Exception("avcodec_open2() error " + ret + ": Could not open video codec.");
                }
                FFmpegLogCallback.logRejectedOptions(options, "avcodec_open2");
                av_dict_free(options);

                /* allocate the encoded raw picture */
                if ((picture = av_frame_alloc()) == null) {
                    releaseUnsafe();
                    throw new FlashbackFFmpegFrameRecorder.Exception("av_frame_alloc() error: Could not allocate picture.");
                }
                picture.pts(0); // magic required by libx264

                /* copy the stream parameters to the muxer */
                if ((ret = avcodec_parameters_from_context(video_st.codecpar(), video_c)) < 0) {
                    releaseUnsafe();
                    throw new FlashbackFFmpegFrameRecorder.Exception("avcodec_parameters_from_context() error " + ret + ": Could not copy the video stream parameters.");
                }

                AVDictionary metadata = new AVDictionary(null);
                for (Entry<String, String> e : videoMetadata.entrySet()) {
                    av_dict_set(metadata, new BytePointer(e.getKey(), charset), new BytePointer(e.getValue(), charset), 0);
                }
                video_st.metadata(metadata);

                for (Entry<String, Buffer> e : videoSideData.entrySet()) {
                    int type = -1;
                    for (int i = 0; i < AV_PKT_DATA_NB; i++) {
                        BytePointer s = av_packet_side_data_name(i);
                        if (s != null && !s.isNull() && e.getKey().equals(s.getString())) {
                            type = i;
                            break;
                        }
                    }
                    Pointer p = new Pointer(e.getValue());
                    AVPacketSideData coded_side_data = video_st.codecpar().coded_side_data();
                    int[] nb_coded_side_data = {video_st.codecpar().nb_coded_side_data()};
                    AVPacketSideData b = av_packet_side_data_new(coded_side_data, nb_coded_side_data, type, p.capacity(), 0);
                    video_st.codecpar().coded_side_data(coded_side_data);
                    video_st.codecpar().nb_coded_side_data(nb_coded_side_data[0]);
                    if (b != null && !b.isNull() && b.data() != null && !b.data().isNull()) {
                        b.data().capacity(p.capacity()).put(p);
                    }
                }
            }

            if (audio_st != null) {
                AVDictionary options = new AVDictionary(null);
                if (audioQuality >= 0) {
                    av_dict_set(options, "crf", "" + audioQuality, 0);
                }
                for (Entry<String, String> e : audioOptions.entrySet()) {
                    av_dict_set(options, e.getKey(), e.getValue(), 0);
                }

                // Enable multithreading when available
                audio_c.thread_count(0);

                /* open the codec */
                if ((ret = avcodec_open2(audio_c, audio_codec, options)) < 0) {
                    releaseUnsafe();
                    av_dict_free(options);
                    throw new FlashbackFFmpegFrameRecorder.Exception("avcodec_open2() error " + ret + ": Could not open audio codec.");
                }
                FFmpegLogCallback.logRejectedOptions(options, "avcodec_open2");
                av_dict_free(options);

                audio_outbuf_size = 256 * 1024;
                audio_outbuf = new BytePointer(av_malloc(audio_outbuf_size));

            /* ugly hack for PCM codecs (will be removed ASAP with new PCM
               support to compute the input frame size in samples */
                if (audio_c.frame_size() <= 1) {
                    audio_outbuf_size = 16 * 1024; // AV_INPUT_BUFFER_MIN_SIZE;
                    audio_input_frame_size = audio_outbuf_size / audio_c.ch_layout().nb_channels();
                    switch (audio_c.codec_id()) {
                        case AV_CODEC_ID_PCM_S16LE:
                        case AV_CODEC_ID_PCM_S16BE:
                        case AV_CODEC_ID_PCM_U16LE:
                        case AV_CODEC_ID_PCM_U16BE:
                            audio_input_frame_size >>= 1;
                            break;
                        default:
                            break;
                    }
                } else {
                    audio_input_frame_size = audio_c.frame_size();
                }
                int planes = av_sample_fmt_is_planar(audio_c.sample_fmt()) != 0 ? audio_c.ch_layout().nb_channels() : 1;
                int data_size = av_samples_get_buffer_size((IntPointer)null, audio_c.ch_layout().nb_channels(),
                    audio_input_frame_size, audio_c.sample_fmt(), 1) / planes;
                samples_out = new BytePointer[planes];
                for (int i = 0; i < samples_out.length; i++) {
                    samples_out[i] = new BytePointer(av_malloc(data_size)).capacity(data_size);
                }
                samples_in = new Pointer[AVFrame.AV_NUM_DATA_POINTERS];

                /* allocate the audio frame */
                if ((frame = av_frame_alloc()) == null) {
                    releaseUnsafe();
                    throw new FlashbackFFmpegFrameRecorder.Exception("av_frame_alloc() error: Could not allocate audio frame.");
                }
                frame.pts(0); // magic required by libvorbis and webm

                /* copy the stream parameters to the muxer */
                if ((ret = avcodec_parameters_from_context(audio_st.codecpar(), audio_c)) < 0) {
                    releaseUnsafe();
                    throw new FlashbackFFmpegFrameRecorder.Exception("avcodec_parameters_from_context() error " + ret + ": Could not copy the audio stream parameters.");
                }

                AVDictionary metadata = new AVDictionary(null);
                for (Entry<String, String> e : audioMetadata.entrySet()) {
                    av_dict_set(metadata, new BytePointer(e.getKey(), charset), new BytePointer(e.getValue(), charset), 0);
                }
                audio_st.metadata(metadata);

                for (Entry<String, Buffer> e : audioSideData.entrySet()) {
                    int type = -1;
                    for (int i = 0; i < AV_PKT_DATA_NB; i++) {
                        BytePointer s = av_packet_side_data_name(i);
                        if (s != null && !s.isNull() && e.getKey().equals(s.getString())) {
                            type = i;
                            break;
                        }
                    }
                    Pointer p = new Pointer(e.getValue());
                    AVPacketSideData coded_side_data = audio_st.codecpar().coded_side_data();
                    int[] nb_coded_side_data = {audio_st.codecpar().nb_coded_side_data()};
                    AVPacketSideData b = av_packet_side_data_new(coded_side_data, nb_coded_side_data, type, p.capacity(), 0);
                    audio_st.codecpar().coded_side_data(coded_side_data);
                    audio_st.codecpar().nb_coded_side_data(nb_coded_side_data[0]);
                    if (b != null && !b.isNull() && b.data() != null && !b.data().isNull()) {
                        b.data().capacity(p.capacity()).put(p);
                    }
                }
            }

            AVDictionary options = new AVDictionary(null);
            for (Entry<String, String> e : this.options.entrySet()) {
                av_dict_set(options, e.getKey(), e.getValue(), 0);
            }

            /* open the output file, if needed */
            if ((oformat.flags() & AVFMT_NOFILE) == 0) {
                AVIOContext pb = new AVIOContext(null);
                if ((ret = avio_open2(pb, filename, AVIO_FLAG_WRITE, null, options)) < 0) {
                    String errorMsg = "avio_open2 error() error " + ret + ": Could not open '" + filename + "'";
                    releaseUnsafe();
                    av_dict_free(options);
                    throw new FlashbackFFmpegFrameRecorder.Exception(errorMsg);
                }
                FFmpegLogCallback.logRejectedOptions(options, "avio_open2");
                oc.pb(pb);
            }

            AVDictionary metadata = new AVDictionary(null);
            for (Entry<String, String> e : this.metadata.entrySet()) {
                av_dict_set(metadata, new BytePointer(e.getKey(), charset), new BytePointer(e.getValue(), charset), 0);
            }
            /* write the stream header, if any */
            if ((ret = avformat_write_header(oc.metadata(metadata), options)) < 0) {
                String errorMsg = "avformat_write_header error() error " + ret + ": Could not write header to '" + filename + "'";
                releaseUnsafe();
                av_dict_free(options);
                throw new FlashbackFFmpegFrameRecorder.Exception(errorMsg);
            }
            FFmpegLogCallback.logRejectedOptions(options, "avformat_write_header");
            av_dict_free(options);

            if (av_log_get_level() >= AV_LOG_INFO) {
                av_dump_format(oc, 0, filename, 1);
            }

            started = true;

        }
    }

    public synchronized void flush() throws FlashbackFFmpegFrameRecorder.Exception {
        /* flush all the buffers */
        while (video_st != null && flushImage());
        while (audio_st != null && recordSamples((Buffer[])null));

        if (video_st != null || audio_st != null) {
            av_interleaved_write_frame(oc, null);
        } else {
            av_write_frame(oc, null);
        }
    }

    public void stop() throws FlashbackFFmpegFrameRecorder.Exception {
        if (oc != null) {
            try {
                flush();

                // write the trailer, if any
                av_write_trailer(oc);
            } finally {
                release();
            }
        }
    }

    private synchronized boolean flushImage() throws FlashbackFFmpegFrameRecorder.Exception {
        if (video_st == null) {
            throw new FlashbackFFmpegFrameRecorder.Exception("No video output stream (Is imageWidth > 0 && imageHeight > 0 and has start() been called?)");
        }
        if (!started) {
            throw new FlashbackFFmpegFrameRecorder.Exception("start() was not called successfully!");
        }

        int ret = avcodec_send_frame(video_c, null);
        if (ret < 0) {
            throw new FlashbackFFmpegFrameRecorder.Exception("avcodec_send_frame() error: " + ret);
        }

        boolean gotVideoPacket = false;
        while (true) {
            ret = av_new_packet(video_pkt, 0);
            if (ret < 0) {
                throw new FlashbackFFmpegFrameRecorder.Exception("av_new_packet() error: " + ret);
            }
            ret = avcodec_receive_packet(video_c, video_pkt);
            if (ret == AVERROR_EAGAIN() || ret == AVERROR_EOF()) {
                av_packet_unref(video_pkt);
                break;
            } else if (ret < 0) {
                av_packet_unref(video_pkt);
                throw new FlashbackFFmpegFrameRecorder.Exception("avcodec_receive_packet() error " + ret + ": Error during video encoding.");
            }
            gotVideoPacket = true;

            av_packet_rescale_ts(video_pkt, video_c.time_base(), video_st.time_base());
            video_pkt.stream_index(video_st.index());

            // write the compressed frame in the media file
            writePacket(video_pkt);
        }

        return gotVideoPacket;

    }

    public synchronized void recordImage(int width, int height, int pixelFormat, ByteBuffer image) throws FlashbackFFmpegFrameRecorder.Exception {
        try (PointerScope scope = new PointerScope()) {

            if (video_st == null) {
                throw new FlashbackFFmpegFrameRecorder.Exception("No video output stream (Is imageWidth > 0 && imageHeight > 0 and has start() been called?)");
            }
            if (!started) {
                throw new FlashbackFFmpegFrameRecorder.Exception("start() was not called successfully!");
            }
            int ret;

            BytePointer data = new BytePointer(image).position(0);

            if (video_c.pix_fmt() != pixelFormat) {
                throw new IllegalArgumentException("Pixel format doesn't match encoder pixel format");
            } else if (video_c.width() != width) {
                throw new IllegalArgumentException("Width doesn't match encoder width");
            } else if (video_c.height() != height) {
                throw new IllegalArgumentException("Height doesn't match encoder height");
            } else {
                av_image_fill_arrays(new PointerPointer(picture), picture.linesize(), data, pixelFormat, width, height, 1);
                picture.format(pixelFormat);
                picture.width(width);
                picture.height(height);
            }

            /* encode the image */
            picture.quality(video_c.global_quality());
            if ((ret = avcodec_send_frame(video_c, picture)) < 0) {
                throw new FlashbackFFmpegFrameRecorder.Exception("avcodec_send_frame() error " + ret + ": Error sending a video frame for encoding.");
            }
            picture.pts(picture.pts() + 1); // magic required by libx264

            while (true) {
                ret = av_new_packet(video_pkt, 0);
                if (ret < 0) {
                    throw new FlashbackFFmpegFrameRecorder.Exception("av_new_packet() error: " + ret);
                }
                ret = avcodec_receive_packet(video_c, video_pkt);
                if (ret == AVERROR_EAGAIN() || ret == AVERROR_EOF()) {
                    av_packet_unref(video_pkt);
                    break;
                } else if (ret < 0) {
                    av_packet_unref(video_pkt);
                    throw new FlashbackFFmpegFrameRecorder.Exception("avcodec_receive_packet() error " + ret + ": Error during video encoding.");
                }

                av_packet_rescale_ts(video_pkt, video_c.time_base(), video_st.time_base());
                video_pkt.stream_index(video_st.index());

                // write the compressed frame in the media file
                writePacket(video_pkt);
            }
        }
    }

    public synchronized boolean recordSamples(Buffer ... samples) throws FlashbackFFmpegFrameRecorder.Exception {
        try (PointerScope scope = new PointerScope()) {
            if (audio_st == null) {
                throw new FlashbackFFmpegFrameRecorder.Exception("No audio output stream (Is audioChannels > 0 and has start() been called?)");
            }
            if (!started) {
                throw new FlashbackFFmpegFrameRecorder.Exception("start() was not called successfully!");
            }

            if (samples == null && samples_convert_ctx == null) {
                // We haven't tried to record any samples yet so we don't need to flush.
                return false;
            }

            int ret;

            int sampleRate = audio_c.sample_rate();
            int audioChannels = audio_c.ch_layout().nb_channels();
            int inputSize = samples != null ? samples[0].limit() - samples[0].position() : 0;
            int inputFormat = samples_format;
            int inputChannels = samples != null && samples.length > 1 ? 1 : audioChannels;
            int inputDepth = 0;
            int outputFormat = audio_c.sample_fmt();
            int outputChannels = samples_out.length > 1 ? 1 : audio_c.ch_layout().nb_channels();
            int outputDepth = av_get_bytes_per_sample(outputFormat);
            if (samples != null && samples[0] instanceof ByteBuffer) {
                inputFormat = samples.length > 1 ? AV_SAMPLE_FMT_U8P : AV_SAMPLE_FMT_U8;
                inputDepth = 1;
                for (int i = 0; i < samples.length; i++) {
                    ByteBuffer b = (ByteBuffer)samples[i];
                    if (samples_in[i] instanceof BytePointer && samples_in[i].capacity() >= inputSize && b.hasArray()) {
                        ((BytePointer)samples_in[i]).position(0).put(b.array(), b.position(), inputSize);
                    } else {
                        if (samples_in[i] != null) {
                            samples_in[i].releaseReference();
                        }
                        samples_in[i] = new BytePointer(b).retainReference();
                    }
                }
            } else if (samples != null && samples[0] instanceof ShortBuffer) {
                inputFormat = samples.length > 1 ? AV_SAMPLE_FMT_S16P : AV_SAMPLE_FMT_S16;
                inputDepth = 2;
                for (int i = 0; i < samples.length; i++) {
                    ShortBuffer b = (ShortBuffer)samples[i];
                    if (samples_in[i] instanceof ShortPointer && samples_in[i].capacity() >= inputSize && b.hasArray()) {
                        ((ShortPointer)samples_in[i]).position(0).put(b.array(), samples[i].position(), inputSize);
                    } else {
                        if (samples_in[i] != null) {
                            samples_in[i].releaseReference();
                        }
                        samples_in[i] = new ShortPointer(b).retainReference();
                    }
                }
            } else if (samples != null && samples[0] instanceof IntBuffer) {
                inputFormat = samples.length > 1 ? AV_SAMPLE_FMT_S32P : AV_SAMPLE_FMT_S32;
                inputDepth = 4;
                for (int i = 0; i < samples.length; i++) {
                    IntBuffer b = (IntBuffer)samples[i];
                    if (samples_in[i] instanceof IntPointer && samples_in[i].capacity() >= inputSize && b.hasArray()) {
                        ((IntPointer)samples_in[i]).position(0).put(b.array(), samples[i].position(), inputSize);
                    } else {
                        if (samples_in[i] != null) {
                            samples_in[i].releaseReference();
                        }
                        samples_in[i] = new IntPointer(b).retainReference();
                    }
                }
            } else if (samples != null && samples[0] instanceof FloatBuffer) {
                inputFormat = samples.length > 1 ? AV_SAMPLE_FMT_FLTP : AV_SAMPLE_FMT_FLT;
                inputDepth = 4;
                for (int i = 0; i < samples.length; i++) {
                    FloatBuffer b = (FloatBuffer)samples[i];
                    if (samples_in[i] instanceof FloatPointer && samples_in[i].capacity() >= inputSize && b.hasArray()) {
                        ((FloatPointer)samples_in[i]).position(0).put(b.array(), b.position(), inputSize);
                    } else {
                        if (samples_in[i] != null) {
                            samples_in[i].releaseReference();
                        }
                        samples_in[i] = new FloatPointer(b).retainReference();
                    }
                }
            } else if (samples != null && samples[0] instanceof DoubleBuffer) {
                inputFormat = samples.length > 1 ? AV_SAMPLE_FMT_DBLP : AV_SAMPLE_FMT_DBL;
                inputDepth = 8;
                for (int i = 0; i < samples.length; i++) {
                    DoubleBuffer b = (DoubleBuffer)samples[i];
                    if (samples_in[i] instanceof DoublePointer && samples_in[i].capacity() >= inputSize && b.hasArray()) {
                        ((DoublePointer)samples_in[i]).position(0).put(b.array(), b.position(), inputSize);
                    } else {
                        if (samples_in[i] != null) {
                            samples_in[i].releaseReference();
                        }
                        samples_in[i] = new DoublePointer(b).retainReference();
                    }
                }
            } else if (samples != null) {
                throw new FlashbackFFmpegFrameRecorder.Exception("Audio samples Buffer has unsupported type: " + samples);
            }

            boolean formatChanged = samples_channels != audioChannels || samples_format != inputFormat || samples_rate != sampleRate;
            if (samples != null && (samples_convert_ctx == null || formatChanged)) {
                if (samples_convert_ctx == null) {
                    samples_convert_ctx = new SwrContext().retainReference();
                }
                if ((ret = swr_alloc_set_opts2(samples_convert_ctx, audio_c.ch_layout(), outputFormat, audio_c.sample_rate(),
                    default_layout, inputFormat, sampleRate, 0, null)) < 0) {
                    throw new FlashbackFFmpegFrameRecorder.Exception("swr_alloc_set_opts2() error " + ret + ": Cannot allocate the conversion context.");
                } else if ((ret = swr_init(samples_convert_ctx)) < 0) {
                    throw new FlashbackFFmpegFrameRecorder.Exception("swr_init() error " + ret + ": Cannot initialize the conversion context.");
                }
                samples_channels = audioChannels;
                samples_format = inputFormat;
                samples_rate = sampleRate;
            }

            for (int i = 0; samples != null && i < samples.length; i++) {
                samples_in[i].position(samples_in[i].position() * inputDepth).
                             limit((samples_in[i].position() + inputSize) * inputDepth);
            }
            while (true) {
                int inputCount = (int)Math.min(samples != null ? (samples_in[0].limit() - samples_in[0].position()) / (inputChannels * inputDepth) : 0, Integer.MAX_VALUE);
                int outputCount = (int)Math.min((samples_out[0].limit() - samples_out[0].position()) / (outputChannels * outputDepth), Integer.MAX_VALUE);
                inputCount = Math.min(inputCount, (outputCount * sampleRate + audio_c.sample_rate() - 1) / audio_c.sample_rate());
                for (int i = 0; samples != null && i < samples.length; i++) {
                    plane_ptr.put(i, samples_in[i]);
                }
                for (int i = 0; i < samples_out.length; i++) {
                    plane_ptr2.put(i, samples_out[i]);
                }
                if (samples == null && inputCount == 0 && plane_ptr != null) {
                    plane_ptr.releaseReference();
                    // needs to be null to flush swr context.
                    plane_ptr = null;
                }
                if ((ret = swr_convert(samples_convert_ctx, plane_ptr2, outputCount, plane_ptr, inputCount)) < 0) {
                    throw new FlashbackFFmpegFrameRecorder.Exception("swr_convert() error " + ret + ": Cannot convert audio samples.");
                } else if (ret == 0 && inputCount == 0) {
                    break;
                }
                for (int i = 0; samples != null && i < samples.length; i++) {
                    samples_in[i].position(samples_in[i].position() + inputCount * inputChannels * inputDepth);
                }
                for (int i = 0; i < samples_out.length; i++) {
                    samples_out[i].position(samples_out[i].position() + ret * outputChannels * outputDepth);
                }

                if (samples == null || samples_out[0].position() >= samples_out[0].limit()) {
                    writeSamples(audio_input_frame_size);
                }
            }

            if (samples == null && samples_out[0].position() > 0) {
                // Typically samples_out[0].limit() is double the audio_input_frame_size --> sampleDivisor = 2
                double sampleDivisor = Math.floor((int)Math.min(samples_out[0].limit(), Integer.MAX_VALUE) / audio_input_frame_size);
                writeSamples((int)Math.floor((int)samples_out[0].position() / sampleDivisor));
                return writeFrame((AVFrame)null);
            }

            return samples != null ? (frame.flags() & AVFrame.AV_FRAME_FLAG_KEY) != 0 : writeFrame((AVFrame)null);

        }
    }

    private void writeSamples(int nb_samples) throws FlashbackFFmpegFrameRecorder.Exception {
        if (samples_out == null || samples_out.length == 0) {
            return;
        }

        frame.nb_samples(nb_samples);
        avcodec_fill_audio_frame(frame, audio_c.ch_layout().nb_channels(), audio_c.sample_fmt(), samples_out[0], (int)samples_out[0].position(), 0);
        for (int i = 0; i < samples_out.length; i++) {
            int linesize = 0;
            if (samples_out[0].position() > 0 && samples_out[0].position() < samples_out[0].limit()) {
                // align the end of the buffer to a 32-byte boundary as sometimes required by FFmpeg
                linesize = ((int)samples_out[i].position() + 31) & ~31;
            } else {
                linesize = (int)Math.min(samples_out[i].limit(), Integer.MAX_VALUE);
            }

            frame.data(i, samples_out[i].position(0));
            frame.linesize(i, linesize);
        }
        frame.ch_layout(audio_c.ch_layout());
        frame.format(audio_c.sample_fmt());
        frame.quality(audio_c.global_quality());
        writeFrame(frame);
        wrote_samples = true;
    }

    private boolean writeFrame(AVFrame frame) throws FlashbackFFmpegFrameRecorder.Exception {
        int ret;

        if ((ret = avcodec_send_frame(audio_c, frame)) < 0) {
            if (frame == null) {
                return false;
            }
            throw new FlashbackFFmpegFrameRecorder.Exception("avcodec_send_frame() error " + ret + ": Error sending an audio frame for encoding.");
        }
        if (frame != null) {
            frame.pts(frame.pts() + frame.nb_samples()); // magic required by libvorbis and webm
        }

        /* if zero size, it means the image was buffered */
        boolean gotAudioPacket = false;
        while (true) {
            ret = av_new_packet(audio_pkt, audio_outbuf_size);
            if (ret < 0) {
                throw new FlashbackFFmpegFrameRecorder.Exception("av_new_packet() error: " + ret);
            }
            ret = avcodec_receive_packet(audio_c, audio_pkt);
            if (ret == AVERROR_EAGAIN() || ret == AVERROR_EOF()) {
                av_packet_unref(audio_pkt);
                break;
            } else if (ret < 0) {
                av_packet_unref(audio_pkt);
                throw new FlashbackFFmpegFrameRecorder.Exception("avcodec_receive_packet() error " + ret + ": Error during audio encoding.");
            }
            gotAudioPacket = true;


            av_packet_rescale_ts(audio_pkt, audio_c.time_base(), audio_st.time_base());
            audio_pkt.flags(audio_pkt.flags() | AV_PKT_FLAG_KEY);
            audio_pkt.stream_index(audio_st.index());

            /* write the compressed frame in the media file */
            writePacket(audio_pkt);

            if (frame == null && !wrote_samples) {
                break;
            }
        }

        return gotAudioPacket;
    }

    private void writePacket(AVPacket avPacket) throws FlashbackFFmpegFrameRecorder.Exception {
        int ret = av_interleaved_write_frame(oc, avPacket);
        if (ret < 0) {
            av_packet_unref(avPacket);
            throw new FlashbackFFmpegFrameRecorder.Exception("av_interleaved_write_frame() error " + ret + " while writing interleaved packet.");
        }
    }

}
