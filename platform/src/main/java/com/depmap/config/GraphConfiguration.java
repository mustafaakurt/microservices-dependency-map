package com.depmap.config;

import com.depmap.graph.GraphWriter;
import com.depmap.merge.ConfidenceScorer;
import com.depmap.merge.DependencyDeriver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.neo4j.core.Neo4jClient;
import org.springframework.transaction.PlatformTransactionManager;

/** Graf yazıcısını Spring Data Neo4j'nin istemcisi ve transaction yöneticisiyle kurar. */
@Configuration(proxyBeanMethods = false)
public class GraphConfiguration {

    @Bean
    GraphWriter graphWriter(Neo4jClient neo4jClient, PlatformTransactionManager transactionManager,
            ConfidenceScorer confidenceScorer, DependencyDeriver dependencyDeriver) {
        return new GraphWriter(neo4jClient, transactionManager, confidenceScorer, dependencyDeriver);
    }
}
