package net.es.nsi.dds.provider;

import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.xml.datatype.DatatypeFactory;
import net.es.nsi.dds.actors.DdsActorController;
import net.es.nsi.dds.dao.CacheProfile;
import net.es.nsi.dds.dao.DdsConfiguration;
import net.es.nsi.dds.dao.DocumentCache;
import net.es.nsi.dds.dao.RepositoryProfile;
import net.es.nsi.dds.jaxb.dds.DocumentEventType;
import net.es.nsi.dds.jaxb.dds.DocumentType;
import net.es.nsi.dds.jaxb.dds.NotificationType;
import net.es.nsi.dds.jaxb.dds.ObjectFactory;
import static org.junit.Assert.assertEquals;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;

/**
 * The same new document arriving twice at once must not fail with 409 and
 * must leave the newest version in the cache.
 */
public class ConcurrentNewDocumentTest {
  private static final ObjectFactory FACTORY = new ObjectFactory();
  private static final String BASE_URL = "http://localhost/dds";
  private static final String V1 = "2026-12-09T10:00:00Z";
  private static final String V2 = "2026-12-09T10:05:00Z";
  private static final int RUNS = 2000;

  private DdsConfiguration config;
  private ExecutorService executor;

  @Before
  public void setUp() {
    config = Mockito.mock(DdsConfiguration.class);
    Mockito.when(config.getBaseURL()).thenReturn(BASE_URL);
    executor = Executors.newFixedThreadPool(2);
  }

  @After
  public void tearDown() {
    executor.shutdownNow();
  }

  private static NotificationType notification(String version) throws Exception {
    DocumentType document = FACTORY.createDocumentType();
    document.setNsa("urn:ogf:network:example.net:2024:nsa:supa");
    document.setType("vnd.ogf.nsi.topology.v2+xml");
    document.setId("urn:ogf:network:example.net:2024:topology");
    document.setVersion(DatatypeFactory.newInstance().newXMLGregorianCalendar(version));
    document.setExpires(DatatypeFactory.newInstance().newXMLGregorianCalendar("2099-01-01T00:00:00Z"));
    NotificationType notification = FACTORY.createNotificationType();
    notification.setEvent(DocumentEventType.ALL);
    notification.setDocument(document);
    return notification;
  }

  private static Callable<Object> arrival(DdsProvider provider, CyclicBarrier barrier, NotificationType notification) {
    return () -> {
      barrier.await(10, TimeUnit.SECONDS);
      return provider.processNotification(notification, Source.NOTIFICATION);
    };
  }

  @Test
  public void sameNewDocumentArrivingTwiceKeepsTheNewestVersion() throws Exception {
    NotificationType v1 = notification(V1);
    NotificationType v2 = notification(V2);
    String documentId = Document.documentId(v1.getDocument());

    for (int run = 0; run < RUNS; run++) {
      DocumentCache cache = new DocumentCache(new CacheProfile(config));
      DocumentCache repository = new DocumentCache(new RepositoryProfile(config));
      DdsProvider provider = new DdsProvider(config, cache, repository, Mockito.mock(DdsActorController.class));
      CyclicBarrier barrier = new CyclicBarrier(2);

      Future<Object> first = executor.submit(arrival(provider, barrier, v1));
      Future<Object> second = executor.submit(arrival(provider, barrier, v2));

      // Neither call may fail, so a 409 DOCUMENT_EXISTS shows up here.
      first.get(10, TimeUnit.SECONDS);
      second.get(10, TimeUnit.SECONDS);

      assertEquals("run " + run, DatatypeFactory.newInstance().newXMLGregorianCalendar(V2),
          cache.get(documentId).getDocument().getVersion());
    }
  }
}
