package net.es.nsi.dds.provider;

/**
 * Where a document change came from, logged with every change. The provider's
 * add and update methods take API, FILE, NOTIFICATION or POLL, and
 * {@link #isLocal()} decides whether the document is also stored in the local
 * repository. The other values only label log lines.
 *
 * @author hacksaw
 */
public enum Source {
    /** The REST API of this DDS. */
    API(true),

    /** A file in the local documents directory. */
    FILE(true),

    /** A notification from a peer DDS. */
    NOTIFICATION(false),

    /** A poll of a peer (Gang of Three or AGOLE). */
    POLL(false),

    /** The expiry audit, which only removes documents. */
    EXPIRY(false),

    /** The cache directory, read back at startup. */
    CACHE(false),

    /** The local repository, read back at startup. */
    REPOSITORY(true);

    private final boolean local;

    Source(boolean local) {
        this.local = local;
    }

    /**
     * @return true when the document belongs to this DDS and is kept in the
     * local repository.
     */
    public boolean isLocal() {
        return local;
    }
}
