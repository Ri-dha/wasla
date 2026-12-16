package iq.wasla.files;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

/** THE-37 R-03: an upload's type comes from its bytes, and its stored name is safe to hand back. */
class FileRulesTest {

    @Test
    void typeIsRecognisedByMagicNumber() {
        assertThat(FileType.sniff("%PDF-1.7\n".getBytes(StandardCharsets.US_ASCII))).contains(FileType.PDF);
        assertThat(FileType.sniff(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0})).contains(FileType.JPEG);
        assertThat(FileType.sniff(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'})).contains(FileType.PNG);
    }

    @Test
    void otherContentIsNotRecognised() {
        assertThat(FileType.sniff("<html><script>".getBytes(StandardCharsets.US_ASCII))).isEmpty();
        assertThat(FileType.sniff("GIF89a".getBytes(StandardCharsets.US_ASCII))).isEmpty();
        assertThat(FileType.sniff(" %PDF-1.7".getBytes(StandardCharsets.US_ASCII))).isEmpty();
        assertThat(FileType.sniff(new byte[] {(byte) 0x89, 'P'})).isEmpty();
        assertThat(FileType.sniff(new byte[0])).isEmpty();
    }

    @Test
    void nameLosesPathsAndUnsafeCharactersAndTakesTheRealExtension() {
        assertThat(FileNames.sanitise("licence.pdf", FileType.PDF)).isEqualTo("licence.pdf");
        assertThat(FileNames.sanitise("scan.pdf", FileType.PNG)).isEqualTo("scan.png");
        assertThat(FileNames.sanitise("C:\\Users\\me\\..\\photo.JPEG", FileType.JPEG)).isEqualTo("photo.jpg");
        assertThat(FileNames.sanitise("../../etc/passwd", FileType.PDF)).isEqualTo("passwd.pdf");
        assertThat(FileNames.sanitise("a\"b\r\nSet-Cookie: x.png", FileType.PNG)).isEqualTo("abSet-Cookie x.png");
        assertThat(FileNames.sanitise("رخصة تجارية.pdf", FileType.PDF)).isEqualTo("رخصة تجارية.pdf");
        // A right-to-left override would show "exe.gnp" as "png.exe".
        assertThat(FileNames.sanitise("invoice\u202Egnp.exe", FileType.PNG)).isEqualTo("invoicegnp.png");
    }

    @Test
    void emptyOrOverlongNamesStillGiveAUsableName() {
        assertThat(FileNames.sanitise(null, FileType.PDF)).isEqualTo("file.pdf");
        assertThat(FileNames.sanitise(" ... ", FileType.PDF)).isEqualTo("file.pdf");
        assertThat(FileNames.sanitise("x".repeat(400) + ".png", FileType.PNG)).hasSize(104);
    }
}
