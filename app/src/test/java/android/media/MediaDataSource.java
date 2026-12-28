package android.media;

/** The one in android.jar only throws; the sources of the player need something to stand on in tests. */
public abstract class MediaDataSource implements java.io.Closeable {
    public abstract int readAt(long position, byte[] buffer, int offset, int size) throws java.io.IOException;
    public abstract long getSize() throws java.io.IOException;
}
