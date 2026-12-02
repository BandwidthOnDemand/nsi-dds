package net.es.nsi.dds.api;

import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.client.WebTarget;
import jakarta.ws.rs.core.Response;

import net.es.nsi.dds.jaxb.DdsParser;
import net.es.nsi.dds.jaxb.dds.ErrorType;
import net.es.nsi.dds.test.TestConfig;
import net.es.nsi.dds.util.NsiConstants;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

/**
 * An unparsable request body is reported as INVALID_XML.
 */
public class InvalidXmlTest {
    private static final String NO_NAMESPACE = """
            <subscriptionRequest>
                <requesterId>urn:ogf:network:example.net:2024:nsa:requester</requesterId>
                <callback>http://localhost:9000/callback</callback>
            </subscriptionRequest>
            """;

    private static TestConfig testConfig;
    private static WebTarget subscriptions;

    @BeforeClass
    public static void oneTimeSetUp() throws Exception {
        testConfig = new TestConfig();
        subscriptions = testConfig.getTarget().path("dds").path("subscriptions");
    }

    @AfterClass
    public static void oneTimeTearDown() throws InterruptedException {
        testConfig.shutdown();
    }

    @Test
    public void subscriptionWithoutNamespaceIsInvalidXml() throws Exception {
        assertInvalidXml(NO_NAMESPACE);
    }

    @Test
    public void emptySubscriptionIsInvalidXml() throws Exception {
        assertInvalidXml("");
    }

    private static void assertInvalidXml(String body) throws Exception {
        try (Response response = subscriptions.request(NsiConstants.NSI_DDS_V1_XML)
                .post(Entity.entity(body, NsiConstants.NSI_DDS_V1_XML))) {
            assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), response.getStatus());

            ErrorType error = DdsParser.getInstance().xml2Error(response.readEntity(String.class));
            assertEquals(DiscoveryError.INVALID_XML.getLabel(), error.getLabel());
            assertFalse(error.getDescription(), error.getDescription().contains("null"));
        }
    }
}
