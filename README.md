# NSI Document Distribution Service
To do a clean install of the `nsi-dds` application we will follow these high level steps:

  * Install software prerequisites.
  * Create an application specific user.
  * Download the `nsi-dds` source from Github.
  * Build the `nsi-dds` application source.
  * Install the `nsi-dds` application runtime.
  * Configure the `nsi-dds` runtime.
  * Configure TLS for secure communications.
  * Install the `nsi-dds` Upstart script allowing `initd` to managed the process lifecycle.
  * Configure Apache httpd mod_proxy as an TLS frontend.
 
## Deployment options
Currently the `nsi-dds` supports standalone communications via unprotected HTTP or protected HTTPS when fronted by Apache mod_proxy.  In a future release secure standalone communications will be supported.

Here is an example deployment diagram:

```
 Address A                               Address B                               localhost (B)
------------                           -------------                             -----------
| Peer DDS | https://<Address B>/dds   |   httpd   | http://localhost:8401/dds   |   DDS   |
|  Server  | ------------------------> | mod_proxy |---------------------------> |  Server |
------------      secured              -------------       unsecured             -----------
     ^                                                                                |
     |                            https://<Address A>/dds                             |
     ----------------------------------------------------------------------------------
                                         secured
```
On the front-end we have Apache httpd with mod_proxy configured to terminate HTTPS on the client side, and proxy HTTP via **localhost** to a protected HTTP port on the DDS server.  The DDS server itself can be configured to communicate with HTTPS back to the peer DDS server.  The peer DDS server dictates the use of HTTP versus HTTPS, but the local DDS server will need to have Java key and trust stores configured properly for SSL communications.

```
 Address A                                                                        Address B
------------                                                                     -----------
| Peer DDS |                      https://<Address B>/dds                        |   DDS   |
|  Server  | ------------------------------------------------------------------> |  Server |
------------                             secured                                 -----------
     ^                                                                                |
     |                            https://<Address A>/dds                             |
     ----------------------------------------------------------------------------------
                                         secured
```
The second supported deployment model is direct SSL communications exposed from the DDS Server.  The DDS server's SSL/TLS will be configured using the Java keystore, and authentication of the client is established using the Java truststore.  Authorization of the client is done using an internal mechanism specified in the configuration file (\<accessControl\> XML element).  This mechanism is described below, but in summary will allow an access control role of read, write, peer, or admin to be assigned for each client accessing the DDS server.

## Software prerequisites
The `nsi-dds` has a runtime dependency on Java ([Oracle-JDK](https://jdk8.java.net/download.html) or OpenJDK), with version 17 or newer required.  If the system does not contain the correct version of Java then a supported version needs to be installed. 

Maven is also required to build the `nsi-dds` module so install if not available on the system.

The current version of the `nsi-dds` needs to be fronted by a **reverse proxy** to provide front end SSL support and access control enforcement.  Although any **reverse proxy** could be used to front the `nsi-dds` application, Apache's [`httpd`](https://httpd.apache.org) has all the required features and will be the reference **reverse proxy** within documentation.  At the moment,  `httpd-2.2.15` and supporting modules has been verified against `nsi-dds`.  If the system does not contain a correct version of both `httpd` and `mod_ssl` then a supported version needs to be installed.

## Create an application specific user

The `nsi-dds` application should be run as a low-privilege user on the target production server. Ideally it should be run as a user created only for the purpose of running the set of software associated with the `nsi-dds` application.  For the remainder of this documentation it is assumed that we are downloading, building, and installing the `nsi-dds` software in the dedicated `safnari` user account.

Create a new user and user group for the `nsi-dds` application if you have not already done so (I.e. `safnari` for installation of `nsi-safnari` application):

```
$ groupadd safnari
$ useradd safnari -g safnari
$ sudo su - safnari
```

## Downloading the source
It is recommended a copy of the source is directly downloaded from the repository using the `git` command so that load tagging during the build process will add the appropriate revision information to your build.  This requires a properly cloned git repository.  Downloading using alternative methods will track the major and minor build versions, but not the specific version within the source code stream.

Perform the following commands in the directory you would like to download the source (for example, `/home/safnari/src/`):

    $ git clone https://github.com/BandwidthOnDemand/nsi-dds.git

If the download reports successful you now have the current version of the `nsi-dds` source code.  If you are downloading `nsi-safnari` and/or `nsi-pce` software packages make sure to get compatible versions.

## Building the source
These instructions assume you have downloaded the `nsi-dds` software package from GitHub and placed it in a common source directory `$SRCDIR` (I.e. `/home/safnari/src/`).  We recommend the built `nsi-dds` application is installed to its own writable runtime directory since caches files are stored under the `nsi-dds/config/cache` directory .  For these instructions (and for the example scripts provided) we will assume the `nsi-dds` applicaiton will be installed into the `/home/safnari/nsi-dds` directory.

You will need to be connected to the Internet when building for the first time as `mvn` will download any needed dependencies.

As application user (I.e. `safnari`):

  * From source directory `nsi-dds` build source: `mvn clean install`.
  * Copy configuration directory `nsi-dds/config` and `nsi-dds/target/dds.jar` to install location.
  * Configure `nsi-dds` runtime.
  * Copy the default DDS Upstart script from source directory `nsi-dds/scripts/nsi-dds.conf` to `/etc/init/nsi-dds.conf`.
  * Configure `/etc/init/nsi-dds.conf` for your DDS runtime configuration.

```
$ cd $SRCDIR/nsi-dds
$ mvn clean install -Dmaven.test.skip=true
$ cp -R config target/dds.jar /home/safnari/nsi-dds
```
Now you are ready to configure the `nsi-dds` runtime.

## Versioning
The release git tag is the only place a version is written by hand. The `pom.xml` version is the
placeholder `0.0.0-SNAPSHOT`; `.github/workflows/build-push-container.yml` checks out with
`fetch-depth: 0`, resolves the version with `git describe --tags --always`, and passes it as
`--build-arg VERSION=...`. The `Dockerfile` then runs `mvn versions:set` before packaging, so a tag
builds `1.5.1` and any other commit builds `1.5.1-3-g1a2b3c4`.

A container build without the argument fails rather than producing a mislabelled image:

```
$ docker build --build-arg VERSION="$(git describe --tags --always)" -t nsi-dds .
```

## Configuring the nsi-dds
Before begining the configuration of your `nsi-dds` instance make sure you have the following information available:

  * Public IP address/hostname for the `nsi-dds` server or fronting HTTP proxy.
  * The NSA identifier that will be assigned to this `nsi-dds` instance.  This will be the same as the colocated NSA, or a unique one if this is a standalone `nsi-dds` instance.
  * The URL of peer DDS instances.
  * The list of URL for any legacy uPA discovery mechanisms that you want to support.
  * Public and private keys for the `nsi-dds` server.
  * Public certificates for peer DDS and uPA you would like to trust.
  
We start with configuring the imbedded HTTP container.

### Configuring the imbedded HTTP container

If you need to change the address or port number for the HTTP container this can be done by editing the configuration file `config/http.json`:

```
{
    "dds": {
        "url": "http://localhost:8401/",
        "packageName": "net.es.nsi.dds",
        "staticPath": "config/www/",
        "wwwPath": "/www"
    }
}
```

When using the Apache `mod_proxy` module as a front end solution we can leave these values as is and point Apache to this internal port for DDS API access.  If this is a standalone instance change the URL to the specific IP address and port for `nsi-dds` access.  The address '0.0.0.0' will bind to all defined addresses including **localhost**.

### Configuring the DDS runtime and peer DDS servers
The basic runtime configuration of the `nsi-dds` is controlled through the `config/dds.xml` configuration file, or the `config/beans.xml` file.  We first start with `config/dds.xml` file:

`vi config/dds.xml`

    <tns:dds xmlns:tns="http://schemas.es.net/nsi/2014/03/dds/configuration"
       xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
        <!-- we need to set this to the uPA's NSA ID so that the local networks are discovered correctly -->
        <nsaId>urn:ogf:network:icair.org:2013:nsa:nsi-am-sl</nsaId>
        <documents>config/documents</documents>
        <cache>config/cache</cache>
        <repository>config/repository</repository>
        <expiryInterval>600</expiryInterval>
        <baseURL>http://nsi-am-sl.northwestern.edu/dds</baseURL>

        <!-- DDS service interfaces. -->
        <peerURL type="application/vnd.ogf.nsi.dds.v1+xml">https://nsi-aggr-west.es.net/discovery</peerURL>
        <peerURL type="application/vnd.ogf.nsi.dds.v1+xml">https://agg.netherlight.net/dds</peerURL>

        <!-- Old AutoGOLE github discovery mechanism. -->
        <peerURL type="application/vnd.ogf.nsi.topology.v1+xml">https://raw.github.com/jeroenh/AutoGOLE-Topologies/master/master.xml</peerURL>
    </tns:dds>

The following XML elements are supported in this configuration file:

  * nsaId - The NSA identifier of the local NSA assocated with this DDS instance.  This value will be used to determine which documents in the DDS document space are associated with the /local URL query.

  * documents - The local directory the DDS will monitor for document file content to auto load into the DDS document space.  This directory is checked for new content every auditInterval.

  * cache - The local directory used to store discovered documents that will be reloaded after a restart of the DDS.  One reloaded an audit occurs to refresh any documents with new versions available.
  
  * repository - The local directory where documents added to the local DDS are stored.  This is different from the cache directory in that the cache directory mirrors the state of the DDS document space, while the repository only holds those documents mastered ("owned") by this DDS server instance.

  * expiryInterval - The number of seconds the DDS will maintain a document after the document's lifetime has been reached.
  
  * baseURL - The base URL of the local DDS service that will be used when registering with peer DDS services.  Is only needed if a peerURL type of "application/vnd.ogf.nsi.dds.v1+xml" is configured.

  * peerURL - Lists peer data sources for the DDS service to utilize for document discovery.  The following type of peerURL are supported:

    ```
    application/vnd.ogf.nsi.dds.v1+xml - A peer DDS server.
    application/vnd.ogf.nsi.nsa.v1+xml - A Gof3 NSA.
    application/vnd.ogf.nsi.topology.v1+xml - The Automated GOLE topology discovery.
    ```

The `config/beans.xml` file contains a number of runtime configuration values for thread pool sizes and discovery audit timers.  These values should only be changed once you have a clear understanding of the different types of discovery mechanisms and their impact on the system.

### Configuring authorization
Authorization in the DDS is either enabled (`<accessControl enabled="true">`) or disabled (`<accessControl enabled="false">`).  If authorization is disabled then all authenticated incoming HTTPS are accepted.  If authorization is enabled then the rules described in the following sections apply.  Access control cannot be enforced on HTTP sessions which are not authenticated.

#### Read Access
The specified DN can read (GET) all document contents of the DDS without restriction.

```
        <rule access="read">
            <dn>CN=Billy Joe Bob,OU=Gator Inc.,ST=FL,C=US</dn>
        </rule>
```

#### Write Access
The specified DN can read (GET) all document contents of the DDS without restriction, and write (POST/PUT/DELETE) document contents of the DDS for a specific `<nsaId>`.  Multiple `<nsaId>` elements can be specified if required.

```
        <rule access="write">
            <dn>CN=sense-rm.es.net,OU=Domain Control Validated</dn>
            <nsaId>urn:ogf:network:es.net:2014:nsa:sense-rm</nsaId>
        </rule>
```

#### Peer Access
The specified DN can read contents of the DDS, can create/modify/edit their own subscriptions, write contents of their own documents, and deliver notifications. Add `<nsaId>` to restrict direct writing of documents to the listed `<nsaId>`.

```
        <rule access="peer">
            <dn>CN=nsi-aggr-west.es.net,OU=Domain Control Validated</dn>
        </rule>
```

#### Admin Access
The specified DN can read contents of the DDS, and write all contents of the DDS including notifications.  DNs listed here also have access to the DDS portal.

```
        <rule access="admin">
            <dn>CN=Bobby Boogy,OU=Gator Inc.,ST=FL,C=US</dn>
        </rule>
```

#### Assembled Example
```
    <!--
        Set enabled="true" if you would like certificate DN authorization enforced.

        ** Read Access **
        The specified DN can only read contents of the DDS.

        <rule access="read">
            <dn>CN=nsi-aggr-west.es.net,OU=Domain Control Validated</dn>
        </rule>

        ** Write Access **
        The specified DN can read contents of the DDS, and write contents of the DDS
        for a specific nsaId.

        <rule access="write">
            <dn>CN=nsi-aggr-west.es.net,OU=Domain Control Validated</dn>
            <nsaId>urn:ogf:network:es.net:2014:nsa:nsi-aggr-west</nsaId>
        </rule>

        ** Admin Access **
        The specified DN can read contents of the DDS, and write all contents of the
        DDS including notifications.  DNs listed here also have access to the DDS portal.

        <rule access="admin">
            <dn>CN=nsi-aggr-west.es.net,OU=Domain Control Validated</dn>
        </rule>

        ** Peer Access **
        The specified DN can read contents of the DDS, can create/modify/edit their own
        susbscriptions, write contents of their own documents, and deliver notifications.
        Add neId to restrict writing documents to the DNs listed here.

        <rule access="peer">
            <dn>CN=nsi-aggr-west.es.net,OU=Domain Control Validated</dn>
        </rule>

    -->
    <accessControl enabled="true">
        <rule access="peer">
            <dn>CN=nsi-aggr-west.es.net,OU=Domain Control Validated</dn>
            <nsaId>urn:ogf:network:es.net:2013:nsa:nsi-aggr-west</nsaId>
            <nsaId>urn:ogf:network:es.net:2013:nsa</nsaId>
        </rule>
    </accessControl>
```

### Configure logging
`nsi-dds` logs through logback.  Without a `logback.xml` it logs at `INFO` to the console, with the `logback.xml` inside the jar.

To change the level or the destination, put a `logback.xml` in the configuration directory (`CONFIG_DIR`).  `entrypoint.sh` passes `$CONFIG_DIR/logback.xml` to the JVM, or the path in `LOGBACK`.  `config/logback.xml` in this repository is an example that logs to a rolling file under `/nsi-dds/log`.  With the Helm chart, add a `logback.xml` to `config.inlineData` and set `config.logback` to `true`; the chart mounts a fixed set of keys, so without it the file is ignored.

Now for the default Java logger:

`vi logging.properties`

Change:

```
java.util.logging.FileHandler.pattern=var/log/jersey.log
```

To:

```
java.util.logging.FileHandler.pattern=/var/log/nsi-dds/jersey.log
```

Make sure to create the `/var/log/nsi-dds` logging directory if configuration was changed and `chown` logging directory to ownership of application account.

```
$ sudo mkdir /var/log/nsi-dds
$ sudo chown safnari.safnari /var/log/nsi-dds
```

#### Following a document change
Document and subscription changes are logged at `INFO`, so debug logging is not needed to follow one change through `nsi-dds`.  Every line for a document carries its `version`, the value other NSI services log as well.

| Line | Logged when |
|------|-------------|
| `notifications: providerId, subscriptionId, nsa, type, id, version, expires, result` | A notification from a peer DDS is accepted, once per document.  `result` is `NEW`, `UPDATED`, `DUPLICATE` (this version is already known) or `OLDER` (a newer version is known). |
| `document added`, `updated` or `deleted: nsa, type, id, version, expires, source` | A document changes.  `source` is `API` (REST), `FILE` (the `documents` directory), `NOTIFICATION` (a peer pushed it) or `POLL` (a Gof3 or A-GOLE poll).  A REST `DELETE` sets `expires` to now; the document is removed later. |
| `document removed: ..., source=EXPIRY` | The expiry audit removes a document.  No notification is sent for this. |
| `document restored: nsa, type, id, version, expires, source` | At startup a document is read back from the cache directory (`source=CACHE`) or the local repository (`source=REPOSITORY`).  The repository documents are then copied into the cache, logged as `repository documents copied into the cache: N`. |
| `delivered requesterId, id, callback, documents, status, duration` | A subscriber answers a notification with HTTP 202.  `documents` lists `id version`. |
| `subscription created`, `updated` or `deleted: requesterId, id, callback` | A subscriber is added, changed or removed, including removal after a failed delivery. |

Any other answer, or no HTTP response, is a failed delivery.  It is logged at `ERROR` with the HTTP `status` (`0` when no HTTP response was received), and the subscription is deleted.  Subscriptions `nsi-dds` makes with a peer DDS are logged as `DDS_SUBSCRIPTION_CREATED` with the subscription `href`.

## Configuring TLS
If you are using a standard `nsi-safnari` deployment then you will want to configure TLS communications.  In this version of `nsi-dds` it is assumed you will be used TLS with the key and trust stores specified on the command line using the standard Java parameters:

```
    -Djavax.net.ssl.trustStore=$TRUSTSTORE \
    -Djavax.net.ssl.trustStorePassword=$PASSWORD \
    -Djavax.net.ssl.keyStore=$KEYSTORE \
    -Djavax.net.ssl.keyStorePassword=$PASSWORD \
```

Alternatively, you can specify the TLS configuration in the `dds.xml` configuration file as follows:

```
    <!-- Set the server context. -->
    <server address="example.net" port="8401" packageName="net.es.nsi.dds" secure="true">
        <static>
            <path>src/test/resources/config/www</path>
            <relative>/www</relative>
        </static>
    </server>

    <!-- Set the client context. -->
    <client maxConnPerRoute="10" maxConnTotal="60" secure="true" />

    <!-- Set production="true" if host and certificate validation should be enforced. -->
    <secure production="true">
        <keyStore type="JKS">
            <file>config/keystore.jks</file>
            <password>changeit</password>
        </keyStore>
        <trustStore type="JKS">
            <file>config/truststore.jks</file>
            <password>changeit</password>
        </trustStore>
    </secure>
```

In both the `<server/>` and `<client/>` elements you can now specify `secure="true"` to enable SSL/TLS intependently.  The `<secure/>` element provides the SSL/TLS configuration information used by both the server and client if `secure="true"`.  As of `ns-dds-1.2.0` the `<secure/>` element has been promoted from a child elemen of `<server/>` and `<client/>` to a standalone element used by both `<server/>` and `<client/>` when needed.
  
## Command line parameters

```
java -jar dds.jar [-base <application directory>] [-config <configDir>] [-ddsConfigFile <filename>]
```
  * **-base** The runtime home directory for the application (defaults to "user.dir").
  
  * **-config** DDS configuration files (defaults to ${user.dir}/config).
  
  * **-ddsConfigFile** Path to your DDS configuration file.
  
As an alternative to these command line parameters, values can be specified using the following System properties:

  * **basedir** The runtime home directory for the application (defaults to "user.dir").
  
  * **configdir** DDS configuration files (defaults to ${user.dir}/config).
  
  * **ddsConfigFile** Path to your DDS configuration file.

## Subscribing to notifications
A client registers a callback URL with `POST /dds/subscriptions`.  The DDS then POSTs a `notifications` document to the callback for each document event.  After each create and edit it also sends the documents already present, in batches of `notificationSize` (5 in `config/beans.xml`).

Create a subscription with `subscription.xml` below.

```
$ curl -i -X POST \
    -H 'Content-Type: application/vnd.ogf.nsi.dds.v1+xml' \
    -H 'Accept: application/vnd.ogf.nsi.dds.v1+xml' \
    --data-binary @subscription.xml \
    http://localhost:8401/dds/subscriptions
```

```
<?xml version="1.0" encoding="UTF-8"?>
<tns:subscriptionRequest xmlns:tns="http://schemas.ogf.org/nsi/2014/02/discovery/types">
    <requesterId>urn:ogf:network:example.net:2024:nsa:requester</requesterId>
    <callback>https://requester.example.net/callback</callback>
    <filter>
        <include>
            <event>All</event>
        </include>
    </filter>
</tns:subscriptionRequest>
```

The response is `201 Created` with the `subscription` in the body and its URL in the `Location` header.  The subscription can be listed, edited with the same body, and deleted:

```
$ curl 'http://localhost:8401/dds/subscriptions?requesterId=urn:ogf:network:example.net:2024:nsa:requester'
$ curl -X PUT -H 'Content-Type: application/vnd.ogf.nsi.dds.v1+xml' -H 'Accept: application/vnd.ogf.nsi.dds.v1+xml' \
    --data-binary @subscription.xml http://localhost:8401/dds/subscriptions/<id>
$ curl -X DELETE http://localhost:8401/dds/subscriptions/<id>
```

The optional `filter` is stored and returned but not applied yet: every subscription receives every document event.

Requirements on the client:

  * The root element is `subscriptionRequest` in the namespace `http://schemas.ogf.org/nsi/2014/02/discovery/types`, with `requesterId` and `callback`.  A body without the namespace is rejected with `400`.
  * The callback must answer `202 Accepted`.  Any other status, or an unreachable callback, makes the DDS delete the subscription.
  * Notifications are sent with the `Content-Type` of the `Accept` header of the latest create or edit request, so send `application/vnd.ogf.nsi.dds.v1+xml` on both.
  * With access control enabled the client DN needs a `peer`, `write` or `admin` rule.

A notification looks like:

```
<ns0:notifications xmlns:ns0="http://schemas.ogf.org/nsi/2014/02/discovery/types"
    providerId="urn:ogf:network:example.net:2024:nsa:dds" id="<subscription id>" href="<subscription url>">
    <ns0:notification>
        <discovered>2026-12-02T17:11:07.000+01:00</discovered>
        <event>New</event>
        <document id="..." href="..." version="..." expires="...">
            <nsa>urn:ogf:network:example.net:2024:nsa:other</nsa>
            <type>vnd.ogf.nsi.nsa.v1+xml</type>
            <content contentType="application/xml" contentTransferEncoding="base64">...</content>
        </document>
    </ns0:notification>
</ns0:notifications>
```

## Install upstart scripts
If you would like `initd` to manage the process lifecycle of `nsi-dds` then you can install the provided upstart configuration file.

```
$ sudo cp $SRCDIR/nsi-dds/scripts/nsi-dds.conf /etc/init
```
Edit `/etc/init/nsi-dds.conf` to match your specific runtime configuration.


```
#!upstart

description "nsi-dds"

env USER=safnari
env GROUP=safnari
env HOME=/home/safnari/nsi-dds
env PORT="8401"
env ADDRESS="127.0.0.1"
env TRUSTSTORE=/home/safnari/jks/truststore.jks
env KEYSTORE=/home/safnari/jks/keystore.jks
env PASSWORD="changeit"

start on started postgresql-9.3
stop on stopping postgresql-9.3

respawn limit 10 5

script
  exec 2>>/var/log/nsi-dds/upstart.log
  set -x

[ -e /home/safnari/nsi-dds/dds.jar ]
exec su -l -s /bin/bash -c 'exec "$0" "$@"' $USER -- /usr/bin/java \
    -Xmx1024m -Djava.net.preferIPv4Stack=true  \
    -Dcom.sun.xml.bind.v2.runtime.JAXBContextImpl.fastBoot=true \
    -Djava.util.logging.config.file="$HOME/config/logging.properties" \
    -Djavax.net.ssl.trustStore=$TRUSTSTORE \
    -Djavax.net.ssl.trustStorePassword=$PASSWORD \
    -Djavax.net.ssl.keyStore=$KEYSTORE \
    -Djavax.net.ssl.keyStorePassword=$PASSWORD \
    -Dbasedir="$HOME" \
    -jar "$HOME/dds.jar" \
end script
```

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). Contributions made with AI tools are welcome, but a human
must review, test and stand behind them.


