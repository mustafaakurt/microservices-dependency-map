package com.depmap.graph;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.neo4j.driver.AuthTokens;
import org.neo4j.driver.Config;
import org.neo4j.driver.Driver;
import org.neo4j.driver.GraphDatabase;
import org.springframework.data.neo4j.core.Neo4jClient;

/** Neo4j'ye ulaşılamıyorsa okuma sınıfı ham sürücü hatası değil GraphUnavailableException atar. */
class GraphReaderUnavailableTest {

    private static Driver driver;
    private static GraphReader reader;

    @BeforeAll
    static void connectToClosedPort() {
        driver = GraphDatabase.driver("bolt://127.0.0.1:" + closedPort(), AuthTokens.basic("neo4j", "unused"),
                Config.builder().withConnectionTimeout(2, TimeUnit.SECONDS).build());
        reader = new GraphReader(Neo4jClient.create(driver));
    }

    @AfterAll
    static void close() {
        driver.close();
    }

    @Test
    void everyReadTranslatesConnectionFailure() {
        assertThatThrownBy(reader::services).isInstanceOf(GraphUnavailableException.class);
        assertThatThrownBy(reader::dependencies).isInstanceOf(GraphUnavailableException.class);
        assertThatThrownBy(reader::callVolumes).isInstanceOf(GraphUnavailableException.class);
        assertThatThrownBy(() -> reader.incomingCalls("s")).isInstanceOf(GraphUnavailableException.class);
        assertThatThrownBy(() -> reader.endpoints("s")).isInstanceOf(GraphUnavailableException.class);
        assertThatThrownBy(() -> reader.topics("s")).isInstanceOf(GraphUnavailableException.class);
    }

    private static int closedPort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
