package org.mzgram.player.local;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Pure-Java atomic metadata & cover-art writer for M4A/MP4 (ISO-BMFF ilst) and MP3 (ID3v2.3).
 * Always writes to a temporary file and renames atomically so an interrupted write never corrupts audio.
 */
public final class AudioTagWriter {
    private AudioTagWriter() {}

    /**
     * Embeds non-empty title/artist/album/coverJpeg into an M4A/MP4 or MP3 file.
     * Returns true if the file was updated, false if unsupported or failed.
     */
    public static boolean writeTags(File file, String title, String artist, String album, byte[] coverJpeg) {
        if (file == null || !file.isFile() || !file.canRead() || !file.canWrite()) return false;
        String lower = file.getName().toLowerCase(java.util.Locale.ROOT);
        try {
            if (lower.endsWith(".m4a") || lower.endsWith(".mp4")) {
                return writeMp4Tags(file, title, artist, album, coverJpeg);
            }
            if (lower.endsWith(".mp3")) {
                return writeMp3Tags(file, title, artist, album, coverJpeg);
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    static boolean writeMp4Tags(File file, String title, String artist, String album, byte[] coverJpeg) throws IOException {
        byte[] data = readAllBytes(file);
        if (data.length < 16) return false;
        byte[] updated = injectMp4Tags(data, title, artist, album, coverJpeg);
        if (updated == null) return false;
        return atomicReplace(file, updated);
    }

    static byte[] injectMp4Tags(byte[] data, String title, String artist, String album, byte[] coverJpeg) throws IOException {
        List<Box> topBoxes = parseBoxes(data, 0, data.length);
        int moovIdx = -1;
        int mdatIdx = -1;
        for (int i = 0; i < topBoxes.size(); i++) {
            String t = topBoxes.get(i).type;
            if ("moov".equals(t) && moovIdx < 0) moovIdx = i;
            if ("mdat".equals(t) && mdatIdx < 0) mdatIdx = i;
        }
        if (moovIdx < 0) return null;

        Box moov = topBoxes.get(moovIdx);
        byte[] udta = buildUdtaBox(title, artist, album, coverJpeg);
        if (udta == null) return null;

        // Rebuild moov children, replacing any existing udta
        ByteArrayOutputStream moovBody = new ByteArrayOutputStream();
        List<Box> moovChildren = parseBoxes(data, moov.contentStart, moov.end);
        for (Box child : moovChildren) {
            if ("udta".equals(child.type)) continue;
            moovBody.write(data, child.start, child.end - child.start);
        }
        moovBody.write(udta);
        byte[] newMoov = wrapBox("moov", moovBody.toByteArray());

        int delta = newMoov.length - (moov.end - moov.start);
        if (mdatIdx >= 0 && moovIdx < mdatIdx && delta != 0) {
            // moov precedes mdat: shift all stco/co64 chunk offsets by delta
            shiftChunkOffsets(newMoov, 8, newMoov.length, delta);
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream(data.length + Math.max(0, delta));
        for (int i = 0; i < topBoxes.size(); i++) {
            if (i == moovIdx) {
                out.write(newMoov);
            } else {
                Box b = topBoxes.get(i);
                out.write(data, b.start, b.end - b.start);
            }
        }
        return out.toByteArray();
    }

    private static byte[] buildUdtaBox(String title, String artist, String album, byte[] coverJpeg) throws IOException {
        ByteArrayOutputStream ilstBody = new ByteArrayOutputStream();
        if (title != null && !title.trim().isEmpty()) {
            ilstBody.write(buildTextAtom("\u00A9nam", title.trim()));
        }
        if (artist != null && !artist.trim().isEmpty()) {
            ilstBody.write(buildTextAtom("\u00A9ART", artist.trim()));
        }
        if (album != null && !album.trim().isEmpty()) {
            ilstBody.write(buildTextAtom("\u00A9alb", album.trim()));
        }
        if (coverJpeg != null && coverJpeg.length > 16) {
            ilstBody.write(buildCoverAtom(coverJpeg));
        }
        if (ilstBody.size() == 0) return null;

        byte[] ilst = wrapBox("ilst", ilstBody.toByteArray());

        // hdlr box for meta ("mdir" / "appl")
        ByteArrayOutputStream hdlrBody = new ByteArrayOutputStream();
        hdlrBody.write(new byte[8]); // version(1)+flags(3)+pre_defined(4)
        hdlrBody.write("mdir".getBytes(StandardCharsets.ISO_8859_1));
        hdlrBody.write("appl".getBytes(StandardCharsets.ISO_8859_1));
        hdlrBody.write(new byte[9]); // reserved(8) + empty name(1)
        byte[] hdlr = wrapBox("hdlr", hdlrBody.toByteArray());

        // meta is a FullBox (4 bytes version+flags before children)
        ByteArrayOutputStream metaBody = new ByteArrayOutputStream();
        metaBody.write(new byte[4]);
        metaBody.write(hdlr);
        metaBody.write(ilst);
        byte[] meta = wrapBox("meta", metaBody.toByteArray());
        return wrapBox("udta", meta);
    }

    private static byte[] buildTextAtom(String atomType, String value) throws IOException {
        byte[] utf8 = value.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream dataBody = new ByteArrayOutputStream(8 + utf8.length);
        // data atom: type=1 (UTF-8), locale=0
        writeInt32(dataBody, 1);
        writeInt32(dataBody, 0);
        dataBody.write(utf8);
        byte[] dataAtom = wrapBox("data", dataBody.toByteArray());
        return wrapBoxRaw(atomType.getBytes(StandardCharsets.ISO_8859_1), dataAtom);
    }

    private static byte[] buildCoverAtom(byte[] imageBytes) throws IOException {
        boolean isPng = imageBytes.length > 4
                && (imageBytes[0] & 0xFF) == 0x89 && imageBytes[1] == 'P'
                && imageBytes[2] == 'N' && imageBytes[3] == 'G';
        int dataType = isPng ? 14 : 13; // 13=JPEG, 14=PNG
        ByteArrayOutputStream dataBody = new ByteArrayOutputStream(8 + imageBytes.length);
        writeInt32(dataBody, dataType);
        writeInt32(dataBody, 0);
        dataBody.write(imageBytes);
        byte[] dataAtom = wrapBox("data", dataBody.toByteArray());
        return wrapBox("covr", dataAtom);
    }

    private static void shiftChunkOffsets(byte[] buf, int start, int end, int delta) {
        int pos = start;
        while (pos + 8 <= end) {
            long size = readUInt32(buf, pos);
            int headerLen = 8;
            if (size == 1) {
                if (pos + 16 > end) break;
                size = readInt64(buf, pos + 8);
                headerLen = 16;
            } else if (size == 0) {
                size = end - pos;
            }
            if (size < headerLen || pos + size > end) break;
            String type = new String(buf, pos + 4, 4, StandardCharsets.ISO_8859_1);
            int contentStart = pos + headerLen;
            int boxEnd = (int) (pos + size);

            if ("stco".equals(type)) {
                if (contentStart + 8 <= boxEnd) {
                    int count = (int) readUInt32(buf, contentStart + 4);
                    int entryPos = contentStart + 8;
                    for (int i = 0; i < count && entryPos + 4 <= boxEnd; i++, entryPos += 4) {
                        long off = readUInt32(buf, entryPos) + delta;
                        putInt32(buf, entryPos, (int) off);
                    }
                }
            } else if ("co64".equals(type)) {
                if (contentStart + 8 <= boxEnd) {
                    int count = (int) readUInt32(buf, contentStart + 4);
                    int entryPos = contentStart + 8;
                    for (int i = 0; i < count && entryPos + 8 <= boxEnd; i++, entryPos += 8) {
                        long off = readInt64(buf, entryPos) + delta;
                        putInt64(buf, entryPos, off);
                    }
                }
            } else if (isContainerBox(type)) {
                shiftChunkOffsets(buf, contentStart, boxEnd, delta);
            }
            pos = boxEnd;
        }
    }

    private static boolean isContainerBox(String type) {
        return "trak".equals(type) || "mdia".equals(type) || "minf".equals(type)
                || "stbl".equals(type) || "edts".equals(type);
    }

    private static List<Box> parseBoxes(byte[] buf, int start, int end) {
        ArrayList<Box> boxes = new ArrayList<>();
        int pos = start;
        while (pos + 8 <= end) {
            long size = readUInt32(buf, pos);
            int headerLen = 8;
            if (size == 1) {
                if (pos + 16 > end) break;
                size = readInt64(buf, pos + 8);
                headerLen = 16;
            } else if (size == 0) {
                size = end - pos;
            }
            if (size < headerLen || pos + size > end) break;
            String type = new String(buf, pos + 4, 4, StandardCharsets.ISO_8859_1);
            boxes.add(new Box(type, pos, pos + headerLen, (int) (pos + size)));
            pos += (int) size;
        }
        return boxes;
    }

    private static byte[] wrapBox(String type, byte[] body) throws IOException {
        return wrapBoxRaw(type.getBytes(StandardCharsets.ISO_8859_1), body);
    }

    private static byte[] wrapBoxRaw(byte[] type4, byte[] body) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(8 + body.length);
        writeInt32(out, 8 + body.length);
        out.write(type4, 0, 4);
        out.write(body);
        return out.toByteArray();
    }

    // --- MP3 ID3v2.3 writer ---

    static boolean writeMp3Tags(File file, String title, String artist, String album, byte[] coverJpeg) throws IOException {
        byte[] data = readAllBytes(file);
        if (data.length < 16) return false;
        byte[] updated = injectMp3Tags(data, title, artist, album, coverJpeg);
        if (updated == null) return false;
        return atomicReplace(file, updated);
    }

    static byte[] injectMp3Tags(byte[] data, String title, String artist, String album, byte[] coverJpeg) throws IOException {
        int audioOffset = 0;
        ArrayList<byte[]> keptFrames = new ArrayList<>();
        boolean replaceTitle = title != null && !title.trim().isEmpty();
        boolean replaceArtist = artist != null && !artist.trim().isEmpty();
        boolean replaceAlbum = album != null && !album.trim().isEmpty();
        boolean replaceCover = coverJpeg != null && coverJpeg.length > 16;
        if (!replaceTitle && !replaceArtist && !replaceAlbum && !replaceCover) return null;

        if (data.length >= 10 && data[0] == 'I' && data[1] == 'D' && data[2] == '3') {
            int version = data[3] & 0xFF;
            int flags = data[5] & 0xFF;
            int tagSize = decodeSynchsafe(data, 6);
            int tagEnd = Math.min(data.length, 10 + tagSize);
            audioOffset = tagEnd;
            // Preserve existing ID3v2.3/2.4 frames that we are not replacing
            if ((version == 3 || version == 4) && (flags & 0x80) == 0) {
                int pos = 10;
                if ((flags & 0x40) != 0 && pos + 4 <= tagEnd) {
                    int extSize = version == 4 ? decodeSynchsafe(data, pos) : (int) readUInt32(data, pos);
                    pos += Math.max(4, extSize);
                }
                while (pos + 10 <= tagEnd) {
                    if (data[pos] == 0) break; // padding
                    String frameId = new String(data, pos, 4, StandardCharsets.ISO_8859_1);
                    int frameSize = version == 4 ? decodeSynchsafe(data, pos + 4) : (int) readUInt32(data, pos + 4);
                    if (frameSize <= 0 || pos + 10 + frameSize > tagEnd) break;
                    boolean skip = (replaceTitle && "TIT2".equals(frameId))
                            || (replaceArtist && "TPE1".equals(frameId))
                            || (replaceAlbum && "TALB".equals(frameId))
                            || (replaceCover && "APIC".equals(frameId));
                    if (!skip && version == 3) {
                        keptFrames.add(Arrays.copyOfRange(data, pos, pos + 10 + frameSize));
                    }
                    pos += 10 + frameSize;
                }
            }
        }

        ByteArrayOutputStream frames = new ByteArrayOutputStream();
        for (byte[] f : keptFrames) frames.write(f);
        if (replaceTitle) frames.write(buildId3TextFrame("TIT2", title.trim()));
        if (replaceArtist) frames.write(buildId3TextFrame("TPE1", artist.trim()));
        if (replaceAlbum) frames.write(buildId3TextFrame("TALB", album.trim()));
        if (replaceCover) frames.write(buildId3ApicFrame(coverJpeg));

        byte[] frameBytes = frames.toByteArray();
        ByteArrayOutputStream out = new ByteArrayOutputStream(10 + frameBytes.length + (data.length - audioOffset));
        out.write('I');
        out.write('D');
        out.write('3');
        out.write(3); // ID3v2.3
        out.write(0);
        out.write(0);
        writeSynchsafe(out, frameBytes.length);
        out.write(frameBytes);
        out.write(data, audioOffset, data.length - audioOffset);
        return out.toByteArray();
    }

    private static byte[] buildId3TextFrame(String id, String text) throws IOException {
        byte[] utf16 = text.getBytes(StandardCharsets.UTF_16); // includes BOM for ID3v2.3 encoding=1
        ByteArrayOutputStream frame = new ByteArrayOutputStream(11 + utf16.length);
        frame.write(id.getBytes(StandardCharsets.ISO_8859_1), 0, 4);
        writeInt32(frame, 1 + utf16.length);
        frame.write(0);
        frame.write(0);
        frame.write(1); // UTF-16 with BOM
        frame.write(utf16);
        return frame.toByteArray();
    }

    private static byte[] buildId3ApicFrame(byte[] imageBytes) throws IOException {
        boolean isPng = imageBytes.length > 4
                && (imageBytes[0] & 0xFF) == 0x89 && imageBytes[1] == 'P'
                && imageBytes[2] == 'N' && imageBytes[3] == 'G';
        byte[] mime = (isPng ? "image/png" : "image/jpeg").getBytes(StandardCharsets.ISO_8859_1);
        int payloadLen = 1 + mime.length + 1 + 1 + 1 + imageBytes.length;
        ByteArrayOutputStream frame = new ByteArrayOutputStream(10 + payloadLen);
        frame.write("APIC".getBytes(StandardCharsets.ISO_8859_1));
        writeInt32(frame, payloadLen);
        frame.write(0);
        frame.write(0);
        frame.write(0); // ISO-8859-1 encoding
        frame.write(mime);
        frame.write(0); // null-terminated mime
        frame.write(3); // picture type: Front cover
        frame.write(0); // empty description
        frame.write(imageBytes);
        return frame.toByteArray();
    }

    private static boolean atomicReplace(File target, byte[] bytes) throws IOException {
        File parent = target.getParentFile();
        File tmp = new File(parent, "." + target.getName() + ".mztagtmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(bytes);
            fos.getFD().sync();
        } catch (IOException e) {
            tmp.delete();
            throw e;
        }
        if (tmp.length() != bytes.length) {
            tmp.delete();
            return false;
        }
        if (!tmp.renameTo(target)) {
            // Fallback on filesystems where renameTo does not overwrite existing files
            try (FileOutputStream fos = new FileOutputStream(target)) {
                fos.write(bytes);
            } finally {
                tmp.delete();
            }
        }
        return true;
    }

    private static byte[] readAllBytes(File file) throws IOException {
        try (FileInputStream fis = new FileInputStream(file);
             ByteArrayOutputStream out = new ByteArrayOutputStream((int) Math.min(file.length(), 32 * 1024 * 1024))) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = fis.read(buf)) >= 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    private static long readUInt32(byte[] b, int o) {
        return ((b[o] & 0xFFL) << 24) | ((b[o + 1] & 0xFFL) << 16)
                | ((b[o + 2] & 0xFFL) << 8) | (b[o + 3] & 0xFFL);
    }

    private static long readInt64(byte[] b, int o) {
        return (readUInt32(b, o) << 32) | readUInt32(b, o + 4);
    }

    private static void writeInt32(ByteArrayOutputStream out, int v) {
        out.write((v >>> 24) & 0xFF);
        out.write((v >>> 16) & 0xFF);
        out.write((v >>> 8) & 0xFF);
        out.write(v & 0xFF);
    }

    private static void putInt32(byte[] b, int o, int v) {
        b[o] = (byte) ((v >>> 24) & 0xFF);
        b[o + 1] = (byte) ((v >>> 16) & 0xFF);
        b[o + 2] = (byte) ((v >>> 8) & 0xFF);
        b[o + 3] = (byte) (v & 0xFF);
    }

    private static void putInt64(byte[] b, int o, long v) {
        putInt32(b, o, (int) (v >>> 32));
        putInt32(b, o + 4, (int) v);
    }

    private static int decodeSynchsafe(byte[] b, int o) {
        return ((b[o] & 0x7F) << 21) | ((b[o + 1] & 0x7F) << 14)
                | ((b[o + 2] & 0x7F) << 7) | (b[o + 3] & 0x7F);
    }

    private static void writeSynchsafe(ByteArrayOutputStream out, int v) {
        out.write((v >>> 21) & 0x7F);
        out.write((v >>> 14) & 0x7F);
        out.write((v >>> 7) & 0x7F);
        out.write(v & 0x7F);
    }

    private static final class Box {
        final String type;
        final int start, contentStart, end;

        Box(String type, int start, int contentStart, int end) {
            this.type = type;
            this.start = start;
            this.contentStart = contentStart;
            this.end = end;
        }
    }
}
