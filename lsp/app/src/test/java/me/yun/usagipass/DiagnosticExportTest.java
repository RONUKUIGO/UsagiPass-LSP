package me.yun.usagipass;

import org.junit.Test;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

public class DiagnosticExportTest {
    private static final long NOW = 1790000000000L;

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static void reject(String value) {
        assertThrows(IOException.class, () -> DiagnosticExport.check(bytes(value), 0));
    }

    @Test public void fixedEventsRoundTrip() throws IOException {
        StringBuilder log = new StringBuilder();
        for (DiagnosticEvent event : DiagnosticEvent.values()) log.append(event.line(NOW));
        assertArrayEquals(bytes(log.toString()), DiagnosticExport.check(bytes(log.toString()), 0));
    }

    @Test public void failedReadRejectsValidOutput() {
        assertThrows(IOException.class,
                () -> DiagnosticExport.check(bytes(DiagnosticEvent.READY.line(NOW)), 1));
    }

    @Test public void emptyOrPartialFileRejected() {
        reject("");
        reject(NOW + " READY");
        reject(NOW + " READY\n\n");
    }

    @Test public void legacyAndMixedLogsRejected() {
        reject(NOW + " EXTRA arbitrary\n");
        reject(DiagnosticEvent.READY.line(NOW) + NOW + " REWRITE https://example.invalid/\n");
        reject(NOW + " COPY sample\n");
    }

    @Test public void invalidTimestampRejected() {
        reject("1 READY\n");
        reject("X790000000000 READY\n");
        reject("1790000000000:READY\n");
    }

    @Test public void unknownEventOrControlBytesRejected() {
        reject(NOW + " OTHER\n");
        reject(NOW + " READY\r\n");
        reject(NOW + " SKIP\0\n");
    }

    @Test public void oversizedInputRejected() {
        assertThrows(IOException.class, () -> DiagnosticExport.check(
                new byte[DiagnosticEvent.MAX_BYTES + 1], 0));
    }

    @Test public void isolatedFromOldDiagnosticFiles() {
        assertNotEquals("usagipass.log", DiagnosticEvent.FILE);
        assertNotEquals("verbose", DiagnosticEvent.ENABLED);
    }

    @Test public void variantSpecificFileAndPackage() {
        String id = "me.yun.usagipass" + (BuildConfig.DEBUG ? ".debug" : "");
        assertEquals(id, BuildConfig.APPLICATION_ID);
        assertEquals(BuildConfig.DEBUG ? "usagipass-debug-events-v2.log"
                : "usagipass-events-v2.log", DiagnosticEvent.FILE);
    }

    @Test public void doesNotAcceptNonAsciiOrEventSuffixes() {
        reject(NOW + " READY☃\n");
        reject(NOW + " SKIP token\n");
        reject(NOW + " SKIP \n");
        reject(NOW + " ready\n");
    }

    @Test public void rejectsOversizedSingleRecord() {
        reject(NOW + " " + new String(new char[4096]).replace('\0', 'x') + "\n");
    }

    @Test public void badFinalRecordRejectsEntireExport() {
        StringBuilder events = new StringBuilder();
        for (int i = 0; i < 5000; i++) events.append(DiagnosticEvent.READY.line(NOW));
        reject(events.append("invalid\n").toString());
    }

    @Test public void acceptsNearlyFullEventFile() throws IOException {
        String entry = DiagnosticEvent.REWRITE.line(NOW);
        StringBuilder log = new StringBuilder();
        while (log.length() + entry.length() <= DiagnosticEvent.MAX_BYTES) log.append(entry);
        byte[] data = bytes(log.toString());
        assertSame(data, DiagnosticExport.check(data, 0));
    }
}
