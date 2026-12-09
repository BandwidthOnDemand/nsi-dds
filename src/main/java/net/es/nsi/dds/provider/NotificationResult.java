package net.es.nsi.dds.provider;

/**
 * What {@link DiscoveryProvider#processNotification} did with a document.
 */
public enum NotificationResult {
    /** The document was not known and has been added. */
    NEW,

    /** A newer version of a known document has replaced it. */
    UPDATED,

    /** The document has the version we already have. */
    DUPLICATE,

    /** The document is older than the version we have. */
    OLDER,

    /** The notification carried no document. */
    NO_DOCUMENT
}
