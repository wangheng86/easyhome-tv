package com.aiyakuaile.easyhome;

import androidx.media3.common.*;
import androidx.media3.common.util.ParsableByteArray;
import androidx.media3.extractor.*;
import androidx.media3.extractor.mp4.Mp4Extractor;
import java.io.EOFException;
import java.io.IOException;
import java.util.Arrays;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class MacExtractor extends ForwardingExtractor {
    private final boolean halfRate;
    private Video video;

    MacExtractor(boolean halfRate) {
        super(new Mp4Extractor());
        this.halfRate = halfRate;
    }

    @Override public void init(ExtractorOutput output) {
        super.init(new ForwardingExtractorOutput(output) {
            @Override public TrackOutput track(int id, int type) {
                TrackOutput target = super.track(id, type);
                if (type != C.TRACK_TYPE_VIDEO) return target;
                return video = new Video(target);
            }
        });
    }

    @Override public void seek(long position, long timeUs) {
        if (video != null) video.used = 0;
        super.seek(position, timeUs);
    }

    private final class Video implements TrackOutput {
        private final TrackOutput target;
        private final ParsableByteArray sample = new ParsableByteArray();
        private byte[] bytes = new byte[128 * 1024];
        private int used;

        Video(TrackOutput target) { this.target = target; }

        @Override public void format(Format format) {
            if (!MimeTypes.VIDEO_H265.equals(format.sampleMimeType) || format.width != 3840
                    || format.height != 2160 || !(format.frameRate >= 239 && format.frameRate <= 241))
                throw new IllegalArgumentException("Unexpected macOS source format");
            target.format(format.buildUpon().setFrameRate(format.frameRate / (halfRate ? 8 : 4)).build());
        }

        private void reserve(int length) {
            if (length < 0 || length > (4 << 20) - used)
                throw new IllegalArgumentException("Invalid HEVC sample size");
            if (used + length > bytes.length)
                bytes = Arrays.copyOf(bytes, Math.max(used + length, Math.min(4 << 20, bytes.length * 2)));
        }

        @Override public int sampleData(DataReader input, int length, boolean allowEnd, int part)
                throws IOException {
            reserve(length);
            int count = input.read(bytes, used, length);
            if (count < 0) {
                if (!allowEnd) throw new EOFException();
                return C.RESULT_END_OF_INPUT;
            }
            used += count;
            return count;
        }

        @Override public void sampleData(ParsableByteArray input, int length, int part) {
            reserve(length);
            input.readBytes(bytes, used, length);
            used += length;
        }

        @Override public void sampleMetadata(long timeUs, int flags, int size, int offset, CryptoData crypto) {
            if (crypto != null || offset != 0 || size != used)
                throw new IllegalArgumentException("Unexpected HEVC sample layout");
            int id = TemporalLayers.temporalId(bytes, used);
            if (id < 0 || id > 4) throw new IllegalArgumentException("Invalid temporal layer");
            // Discard enhancement layers before queuing. Keep original PTS and decoding order.
            if (TemporalLayers.keep(id, halfRate)) {
                sample.reset(bytes, used);
                target.sampleData(sample, used);
                target.sampleMetadata(timeUs, flags, used, 0, null);
            }
            used = 0;
        }
    }
}
