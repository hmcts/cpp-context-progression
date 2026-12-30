package uk.gov.moj.cpp.progression.utils;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;

/**
 * Captures what is logged while it is open. The tests log through slf4j-simple, which writes to
 * System.err. Always assert on something that should be logged as well as on what should not be,
 * so that a test cannot pass because nothing was captured.
 */
public final class LogCapture implements AutoCloseable {

    private final PrintStream originalErr = System.err;
    private final ByteArrayOutputStream captured = new ByteArrayOutputStream();

    private LogCapture() {
        System.setErr(new PrintStream(captured, true, UTF_8));
    }

    public static LogCapture start() {
        return new LogCapture();
    }

    public String output() {
        return captured.toString(UTF_8);
    }

    @Override
    public void close() {
        System.setErr(originalErr);
    }
}
