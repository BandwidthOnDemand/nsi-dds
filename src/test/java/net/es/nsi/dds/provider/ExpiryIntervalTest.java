package net.es.nsi.dds.provider;

import java.io.File;
import java.util.Date;
import java.util.GregorianCalendar;
import javax.xml.datatype.DatatypeFactory;
import javax.xml.datatype.XMLGregorianCalendar;
import net.es.nsi.dds.actors.DdsActorController;
import net.es.nsi.dds.dao.CacheProfile;
import net.es.nsi.dds.dao.DdsConfiguration;
import net.es.nsi.dds.dao.DocumentCache;
import net.es.nsi.dds.dao.RepositoryProfile;
import net.es.nsi.dds.jaxb.DdsParser;
import net.es.nsi.dds.jaxb.dds.DocumentType;
import net.es.nsi.dds.jaxb.dds.ObjectFactory;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockito.Mockito;

/**
 * A document is kept for expiryInterval seconds after its expires time, so
 * clients have time to see a delete (expires set to now).
 */
public class ExpiryIntervalTest {
  private static final ObjectFactory FACTORY = new ObjectFactory();
  private static final String BASE_URL = "http://localhost/dds";
  private static final long INTERVAL = 600;
  private static final long MINUTE = 60 * 1000;

  @Rule
  public TemporaryFolder folder = new TemporaryFolder();

  private DdsConfiguration config;
  private File cacheDir;
  private File documentsDir;

  @Before
  public void setUp() throws Exception {
    cacheDir = folder.newFolder("cache");
    documentsDir = folder.newFolder("documents");
    config = Mockito.mock(DdsConfiguration.class);
    Mockito.when(config.getBaseURL()).thenReturn(BASE_URL);
    Mockito.when(config.getExpiryInterval()).thenReturn(INTERVAL);
    Mockito.when(config.getCache()).thenReturn(cacheDir.getAbsolutePath());
    Mockito.when(config.getDocuments()).thenReturn(documentsDir.getAbsolutePath());
  }

  private static DocumentType document(String id, long expiresOffsetMillis) throws Exception {
    GregorianCalendar expires = new GregorianCalendar();
    expires.setTime(new Date(System.currentTimeMillis() + expiresOffsetMillis));
    GregorianCalendar version = new GregorianCalendar();
    version.setTime(new Date(System.currentTimeMillis() - 60 * MINUTE));
    XMLGregorianCalendar xmlExpires = DatatypeFactory.newInstance().newXMLGregorianCalendar(expires);
    XMLGregorianCalendar xmlVersion = DatatypeFactory.newInstance().newXMLGregorianCalendar(version);

    DocumentType document = FACTORY.createDocumentType();
    document.setNsa("urn:ogf:network:example.net:2024:nsa:supa");
    document.setType("vnd.ogf.nsi.topology.v2+xml");
    document.setId(id);
    document.setVersion(xmlVersion);
    document.setExpires(xmlExpires);
    return document;
  }

  private static String key(String id) throws Exception {
    return new Document(document(id, 0), BASE_URL).getId();
  }

  private static void put(DocumentCache cache, DocumentType document) throws Exception {
    Document entry = new Document(document, BASE_URL);
    cache.put(entry.getId(), entry);
  }

  private static File write(File dir, String name, DocumentType document) throws Exception {
    File file = new File(dir, name + ".xml");
    DdsParser.getInstance().writeDocument(file.getAbsolutePath(), document);
    return file;
  }

  @Test
  public void expireKeepsDocumentsInsideTheWindow() throws Exception {
    DocumentCache cache = new DocumentCache(new CacheProfile(config));
    // Expired 5 minutes ago: still inside the 10 minute window.
    put(cache, document("recent", -5 * MINUTE));
    // Expires in 5 minutes: not expired at all.
    put(cache, document("future", 5 * MINUTE));
    // Expired 15 minutes ago: outside the window.
    put(cache, document("old", -15 * MINUTE));

    cache.expire();

    assertNotNull(cache.get(key("recent")));
    assertNotNull(cache.get(key("future")));
    assertNull(cache.get(key("old")));
  }

  @Test
  public void loadDirectoryKeepsDocumentsInsideTheWindow() throws Exception {
    File recent = write(cacheDir, "recent", document("recent", -5 * MINUTE));
    File future = write(cacheDir, "future", document("future", 5 * MINUTE));
    File old = write(cacheDir, "old", document("old", -15 * MINUTE));

    DocumentCache cache = new DocumentCache(new CacheProfile(config));
    cache.load();

    assertNotNull(cache.get(key("recent")));
    assertNotNull(cache.get(key("future")));
    assertNull(cache.get(key("old")));
    assertTrue(recent.exists());
    assertTrue(future.exists());
    assertFalse(old.exists());
  }

  @Test
  public void loadDocumentsKeepsFilesInsideTheWindow() throws Exception {
    File recent = write(documentsDir, "recent", document("recent", -5 * MINUTE));
    File future = write(documentsDir, "future", document("future", 5 * MINUTE));
    File old = write(documentsDir, "old", document("old", -15 * MINUTE));

    DocumentCache cache = new DocumentCache(new CacheProfile(config));
    DocumentCache repository = new DocumentCache(new RepositoryProfile(config));
    DdsProvider provider = new DdsProvider(config, cache, repository, Mockito.mock(DdsActorController.class));
    provider.loadDocuments();

    assertTrue(recent.exists());
    assertTrue(future.exists());
    assertFalse(old.exists());
  }
}
