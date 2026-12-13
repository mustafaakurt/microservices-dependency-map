package com.depmap.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.depmap.adapter.SourceAdapter;
import com.depmap.adapter.staticscan.StaticAdapter;
import com.depmap.adapter.staticscan.StaticScanException;
import com.depmap.testsupport.TestbedServices;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/** STATIC_SCAN_ROOTS: boşsa kaynak devre dışı ve uyarılı, açılış durmaz; olmayan yol yalnızca turda FAILED olur. */
@ExtendWith(OutputCaptureExtension.class)
class StaticScanStartupTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(Config.class);

    @Test
    void emptySettingDisablesSourceWithWarningAndStartupContinues(CapturedOutput output) {
        runner.run(ctx -> {
            assertThat(ctx).hasNotFailed();
            StaticAdapter adapter = ctx.getBean(StaticAdapter.class);
            assertThat(adapter.enabled()).isFalse();
            assertThat(adapter.warnings()).anySatisfy(w -> assertThat(w).contains(StaticAdapter.NOT_CONFIGURED));
            // IngestService adapter listesini SourceAdapter bean'lerinden alır.
            assertThat(ctx.getBeansOfType(SourceAdapter.class)).containsValue(adapter);
        });
        assertThat(output).contains("WARN").contains(StaticAdapter.NOT_CONFIGURED);
    }

    @Test
    void configuredRootsAreScanned() {
        runner.withPropertyValues("STATIC_SCAN_ROOTS=" + TestbedServices.scanRootsProperty()).run(ctx -> {
            assertThat(ctx).hasNotFailed();
            StaticAdapter adapter = ctx.getBean(StaticAdapter.class);
            assertThat(adapter.enabled()).isTrue();
            assertThat(adapter.collect()).isNotEmpty();
        });
    }

    @Test
    void missingPathDoesNotStopStartupButFailsCollect() {
        runner.withPropertyValues("STATIC_SCAN_ROOTS=/no/such/service").run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThatThrownBy(ctx.getBean(StaticAdapter.class)::collect).isInstanceOf(StaticScanException.class);
        });
    }

    @Configuration
    @EnableConfigurationProperties(PlatformProperties.class)
    @Import(StaticScanConfiguration.class)
    static class Config {
    }
}
