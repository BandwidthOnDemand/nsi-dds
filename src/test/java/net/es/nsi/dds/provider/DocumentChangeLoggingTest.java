package net.es.nsi.dds.provider;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.io.File;
import java.io.FileNotFoundException;
import java.util.List;
import java.util.stream.Collectors;
import javax.xml.datatype.DatatypeConfigurationException;
import javax.xml.datatype.DatatypeFactory;
import javax.xml.datatype.XMLGregorianCalendar;
import net.es.nsi.dds.actors.DdsActorController;
import net.es.nsi.dds.dao.CacheProfile;
import net.es.nsi.dds.dao.DdsConfiguration;
import net.es.nsi.dds.dao.DdsProfile;
import net.es.nsi.dds.dao.DocumentCache;
import net.es.nsi.dds.dao.RepositoryProfile;
import net.es.nsi.dds.jaxb.dds.DocumentEventType;
import net.es.nsi.dds.jaxb.dds.DocumentType;
import net.es.nsi.dds.jaxb.dds.NotificationType;
import net.es.nsi.dds.jaxb.dds.ObjectFactory;
import net.es.nsi.dds.jaxb.dds.SubscriptionRequestType;
import net.es.nsi.dds.management.logs.DdsErrors;
import net.es.nsi.dds.management.logs.DdsLogger;
import net.es.nsi.dds.management.logs.DdsLogs;
import net.es.nsi.dds.util.NsiConstants;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockito.Mockito;
import org.slf4j.LoggerFactory;

/**
 * Document and subscription changes are logged at INFO, with the document
 * version that lets one change be followed through the logs of several
 * services.
 */
public class DocumentChangeLoggingTest {
  private static final ObjectFactory FACTORY = new ObjectFactory();
  private static final String NSA = "urn:ogf:network:example.net:2024:nsa:supa";
  private static final String TYPE = "vnd.ogf.nsi.topology.v2+xml";
  private static final String ID = "urn:ogf:network:example.net:2024:topology";
  private static final String V1 = "2026-12-09T10:00:00Z";
  private static final String V2 = "2026-12-09T10:05:00Z";
  private static final String FUTURE = "2099-01-01T00:00:00Z";
  private static final String PAST = "2020-01-01T00:00:00Z";
  private static final String BASE_URL = "http://localhost/dds";
  private static final String PCE = "urn:ogf:network:example.net:2024:nsa:pce";
  private static final String CALLBACK = "https://pce.example.net/dds/notifications";

  @Rule
  public TemporaryFolder folder = new TemporaryFolder();

  private DdsConfiguration config;
  private DdsProfile profile;
  private DocumentCache cache;
  private DocumentCache repository;
  private DdsProvider provider;
  private ListAppender<ILoggingEvent> appender;
  private Logger logger;

  @Before
  public void setUp() throws FileNotFoundException {
    config = Mockito.mock(DdsConfiguration.class);
    Mockito.when(config.getBaseURL()).thenReturn(BASE_URL);

    // The mock has no cache or repository directory, so no document files are written.
    profile = new CacheProfile(config);
    cache = new DocumentCache(profile);
    repository = new DocumentCache(new RepositoryProfile(config));
    provider = new DdsProvider(config, cache, repository, Mockito.mock(DdsActorController.class));

    appender = new ListAppender<>();
    appender.start();
    logger = (Logger) LoggerFactory.getLogger("net.es.nsi.dds");
    logger.addAppender(appender);
  }

  @After
  public void tearDown() {
    logger.detachAppender(appender);
  }

  /** A cache whose audit finds a document, but whose remove() then returns the given result. */
  private DocumentCache cacheWhoseRemoveReturns(Document removed) throws Exception {
    DocumentCache racing = new DocumentCache(profile) {
      @Override
      public Document remove(String id) {
        return removed;
      }
    };
    racing.put("old", new Document(document(V1, PAST), BASE_URL));
    return racing;
  }

  private static XMLGregorianCalendar time(String lexical) throws DatatypeConfigurationException {
    return DatatypeFactory.newInstance().newXMLGregorianCalendar(lexical);
  }

  private static DocumentType document(String version, String expires) throws DatatypeConfigurationException {
    DocumentType document = FACTORY.createDocumentType();
    document.setNsa(NSA);
    document.setType(TYPE);
    document.setId(ID);
    document.setVersion(time(version));
    document.setExpires(time(expires));
    return document;
  }

  private static NotificationType notification(DocumentType document) {
    NotificationType notification = FACTORY.createNotificationType();
    notification.setEvent(DocumentEventType.ALL);
    notification.setDocument(document);
    return notification;
  }

  private static SubscriptionRequestType subscriptionRequest(String requesterId, String callback) {
    SubscriptionRequestType request = FACTORY.createSubscriptionRequestType();
    request.setRequesterId(requesterId);
    request.setCallback(callback);
    return request;
  }

  private static String fields(String version, String expires) {
    return "nsa=" + NSA + ", type=" + TYPE + ", id=" + ID + ", version=" + version + ", expires=" + expires;
  }

  private List<String> messages(Level level) {
    return appender.list.stream()
        .filter(event -> event.getLevel() == level)
        .map(ILoggingEvent::getFormattedMessage)
        .collect(Collectors.toList());
  }

  private List<String> info() {
    return messages(Level.INFO);
  }

  /** Write the document to a new directory the way the cache does, and return the directory. */
  private File writeToFolder(String name, DocumentType document) throws Exception {
    File directory = folder.newFolder(name);
    Mockito.when(config.getCache()).thenReturn(directory.getAbsolutePath());
    new DocumentCache(new CacheProfile(config)).put("any", new Document(document, BASE_URL));
    return directory;
  }

  /** A cache that reads the directories in the order given, like a startup that finds several files. */
  private DocumentCache restoreInOrder(File... directories) throws Exception {
    Mockito.when(config.getCache()).thenReturn(directories[0].getAbsolutePath());
    DocumentCache restored = new DocumentCache(new CacheProfile(config));
    appender.list.clear();
    for (File directory : directories) {
      restored.loadDirectory(directory.getAbsolutePath());
    }
    return restored;
  }

  private List<String> restoredLines() {
    return info().stream().filter(line -> line.startsWith("document restored")).collect(Collectors.toList());
  }

  @Test
  public void newDocumentFromNotificationIsLoggedAsAdded() throws Exception {
    NotificationResult result = provider.processNotification(notification(document(V1, FUTURE)), Source.NOTIFICATION);

    assertEquals(NotificationResult.NEW, result);
    assertEquals(List.of("document added: " + fields(V1, FUTURE) + ", source=NOTIFICATION"), info());
  }

  @Test
  public void newerVersionIsLoggedAsUpdatedWithTheSourceThatDeliveredIt() throws Exception {
    provider.processNotification(notification(document(V1, FUTURE)), Source.NOTIFICATION);
    appender.list.clear();

    NotificationResult result = provider.processNotification(notification(document(V2, FUTURE)), Source.POLL);

    assertEquals(NotificationResult.UPDATED, result);
    assertEquals(List.of("document updated: " + fields(V2, FUTURE) + ", source=POLL"), info());
  }

  @Test
  public void sameVersionIsADuplicateAndNotLogged() throws Exception {
    provider.processNotification(notification(document(V2, FUTURE)), Source.POLL);
    appender.list.clear();

    NotificationResult result = provider.processNotification(notification(document(V2, FUTURE)), Source.NOTIFICATION);

    assertEquals(NotificationResult.DUPLICATE, result);
    assertEquals(List.of(), info());
  }

  @Test
  public void olderVersionIsIgnoredAndNotLogged() throws Exception {
    provider.processNotification(notification(document(V2, FUTURE)), Source.POLL);
    appender.list.clear();

    NotificationResult result = provider.processNotification(notification(document(V1, FUTURE)), Source.NOTIFICATION);

    assertEquals(NotificationResult.OLDER, result);
    assertEquals(List.of(), info());
  }

  @Test
  public void notificationWithoutDocumentIsReported() {
    NotificationResult result = provider.processNotification(notification(null), Source.NOTIFICATION);

    assertEquals(NotificationResult.NO_DOCUMENT, result);
    assertEquals(List.of(), info());
  }

  @Test
  public void deleteIsLoggedWithTheTimeItExpires() throws Exception {
    provider.addDocument(document(V1, FUTURE), Source.API);
    appender.list.clear();

    Document deleted = provider.deleteDocument(NSA, TYPE, ID);

    String now = deleted.getDocument().getVersion().toString();
    assertEquals(deleted.getDocument().getExpires().toString(), now);
    assertEquals(List.of("document deleted: " + fields(now, now) + ", source=API"), info());
  }

  @Test
  public void expiredDocumentIsLoggedAsRemoved() throws Exception {
    provider.addDocument(document(V1, PAST), Source.NOTIFICATION);
    appender.list.clear();

    cache.expire();

    assertEquals(0, cache.values().size());
    assertEquals(List.of("document removed: " + fields(V1, PAST) + ", source=EXPIRY"), info());
  }

  @Test
  public void documentThatHasNotExpiredIsKeptAndNotLogged() throws Exception {
    provider.addDocument(document(V1, FUTURE), Source.NOTIFICATION);
    appender.list.clear();

    cache.expire();

    assertEquals(1, cache.values().size());
    assertEquals(List.of(), info());
  }

  @Test
  public void documentsFromThisDdsAreKeptInTheRepository() throws Exception {
    provider.addDocument(document(V1, FUTURE), Source.API);
    assertEquals(1, repository.values().size());

    provider.updateDocument(document(V2, FUTURE), Source.FILE);
    assertEquals(V2, repository.values().iterator().next().getDocument().getVersion().toString());
  }

  @Test
  public void documentsFromPeersAreNotKeptInTheRepository() throws Exception {
    provider.addDocument(document(V1, FUTURE), Source.NOTIFICATION);
    provider.updateDocument(document(V2, FUTURE), Source.POLL);

    assertEquals(0, repository.values().size());
  }

  @Test
  public void subscriptionsAreLoggedWhenCreatedUpdatedAndDeleted() {
    Subscription subscription = provider.addSubscription(subscriptionRequest(PCE, CALLBACK), NsiConstants.NSI_DDS_V1_XML);
    assertEquals(List.of("subscription created: requesterId=" + PCE + ", id=" + subscription.getId()
        + ", callback=" + CALLBACK), info());

    appender.list.clear();
    String moved = "https://pce2.example.net/dds/notifications";
    provider.editSubscription(subscription.getId(), subscriptionRequest(PCE, moved), NsiConstants.NSI_DDS_V1_XML);
    assertEquals(List.of("subscription updated: requesterId=" + PCE + ", id=" + subscription.getId()
        + ", callback=" + moved), info());

    appender.list.clear();
    provider.deleteSubscription(subscription.getId());
    assertEquals(List.of("subscription deleted: requesterId=" + PCE + ", id=" + subscription.getId()
        + ", callback=" + moved), info());
  }

  @Test
  public void expiryLogsTheDocumentThatWasRemovedNotTheOneTheAuditSaw() throws Exception {
    // A newer version replaced the one the audit looked at before it removed the entry.
    cacheWhoseRemoveReturns(new Document(document(V2, PAST), BASE_URL)).expire();

    assertEquals(List.of("document removed: " + fields(V2, PAST) + ", source=EXPIRY"), info());
  }

  @Test
  public void expiryLogsNothingWhenTheDocumentWasAlreadyRemoved() throws Exception {
    cacheWhoseRemoveReturns(null).expire();

    assertEquals(List.of(), info());
  }

  @Test
  public void documentReadBackFromTheCacheDirectoryIsLoggedAsRestored() throws Exception {
    File directory = writeToFolder("cache", document(V1, FUTURE));

    DocumentCache restored = restoreInOrder(directory);

    assertEquals(1, restored.values().size());
    assertEquals(List.of("document restored: " + fields(V1, FUTURE) + ", source=CACHE"), restoredLines());
  }

  @Test
  public void documentReadBackFromTheRepositoryIsLoggedWithThatSource() throws Exception {
    File directory = writeToFolder("repository", document(V1, FUTURE));
    Mockito.when(config.getRepository()).thenReturn(directory.getAbsolutePath());
    appender.list.clear();

    new DocumentCache(new RepositoryProfile(config)).load();

    assertEquals(List.of("document restored: " + fields(V1, FUTURE) + ", source=REPOSITORY"), restoredLines());
  }

  @Test
  public void newerVersionFoundLaterReplacesTheRestoredOne() throws Exception {
    File older = writeToFolder("older", document(V1, FUTURE));
    File newer = writeToFolder("newer", document(V2, FUTURE));

    DocumentCache restored = restoreInOrder(older, newer);

    assertEquals(V2, restored.values().iterator().next().getDocument().getVersion().toString());
    assertEquals(List.of("document restored: " + fields(V1, FUTURE) + ", source=CACHE",
        "document restored: " + fields(V2, FUTURE) + ", source=CACHE"), restoredLines());
  }

  @Test
  public void olderVersionFoundLaterIsNotRestored() throws Exception {
    File newer = writeToFolder("newer", document(V2, FUTURE));
    File older = writeToFolder("older", document(V1, FUTURE));

    DocumentCache restored = restoreInOrder(newer, older);

    assertEquals(V2, restored.values().iterator().next().getDocument().getVersion().toString());
    assertEquals(List.of("document restored: " + fields(V2, FUTURE) + ", source=CACHE"), restoredLines());
  }

  @Test
  public void repositoryCopiedIntoTheCacheIsLogged() throws Exception {
    repository.put("any", new Document(document(V1, FUTURE), BASE_URL));

    provider.init();

    assertEquals(List.of("repository documents copied into the cache: 1"), info());
  }

  @Test
  public void managementLogLinesCannotBeForgedByPeerValues() {
    DdsLogger.getInstance().log(DdsLogs.DDS_SUBSCRIPTION_CREATED, "http://peer\nforged", "href\r\nINFO forged");
    DdsLogger.getInstance().error(DdsErrors.DDS_NOTIFICATION_SUBSCRIPTION_NOT_FOUND, "id", "x\ny");

    assertEquals(List.of("code: 6001, label: DDS_SUBSCRIPTION_CREATED, resource: http://peer?forged, description: href??INFO forged"),
        info());
    assertEquals(List.of("code: 7002, label: DDS_NOTIFICATION_SUBSCRIPTION_NOT_FOUND, resource: id, description: "
        + "Subscription for incoming notification not found (x?y)."), messages(Level.ERROR));
  }

  @Test
  public void controlCharactersFromPeersCannotStartALogLine() throws Exception {
    DocumentType hostile = document(V1, FUTURE);
    hostile.setId("urn:x\n2026-12-09 INFO forged");
    provider.processNotification(notification(hostile), Source.NOTIFICATION);

    provider.addSubscription(subscriptionRequest("pce\r\nINFO forged", CALLBACK), NsiConstants.NSI_DDS_V1_XML);

    List<String> lines = info();
    assertEquals(2, lines.size());
    assertEquals("document added: nsa=" + NSA + ", type=" + TYPE + ", id=urn:x?2026-12-09 INFO forged, version=" + V1
        + ", expires=" + FUTURE + ", source=NOTIFICATION", lines.get(0));
    assertTrue(lines.get(1).startsWith("subscription created: requesterId=pce??INFO forged, id="));
  }
}
