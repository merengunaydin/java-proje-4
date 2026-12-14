package com.campusfood.server;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Counts the bytes of one incoming message and fails when it gets too large.
 * The client handler calls {@link #startMessage()} before reading each request, so the
 * limit applies to a single request, not to the whole (possibly hours long) session.
 */
final class MessageSizeLimiter extends FilterInputStream {

    private final long maxBytes;
    private long count;

    MessageSizeLimiter(InputStream in, long maxBytes) {
        super(in);
        this.maxBytes = maxBytes;
    }

    /** Starts counting a new message. */
    void startMessage() {
        count = 0;
    }

    @Override
    public int read() throws IOException {
        int b = super.read();
        if (b >= 0) {
            add(1);
        }
        return b;
    }

    @Override
    public int read(byte[] b, int off, int len) throws IOException {
        int n = super.read(b, off, len);
        if (n > 0) {
            add(n);
        }
        return n;
    }

    @Override
    public long skip(long n) throws IOException {
        long skipped = super.skip(n);
        add(skipped);
        return skipped;
    }

    private void add(long n) throws IOException {
        count += n;
        if (count > maxBytes) {
            throw new IOException("Message larger than " + maxBytes + " bytes");
        }
    }
}
