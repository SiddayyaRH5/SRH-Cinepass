package com.srh.cinepass;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Static configuration checks for migration-driven production schema ownership. */
class Phase30HConfigTests {

    @Test
    void productionDefaultsToHibernateValidate() throws IOException {
        String properties = Files.readString(Path.of("src", "main", "resources", "application.properties"));
        assertThat(properties).contains(
                "spring.jpa.hibernate.ddl-auto=${HIBERNATE_DDL_AUTO:validate}");
        assertThat(properties).doesNotContain("spring.jpa.hibernate.ddl-auto=update");
        assertThat(properties).doesNotContain("spring.jpa.hibernate.ddl-auto=create");
    }

    @Test
    void testProfileStillUsesCreateDrop() throws IOException {
        String properties = Files.readString(Path.of("src", "test", "resources", "application.properties"));
        assertThat(properties).contains("spring.jpa.hibernate.ddl-auto=create-drop");
    }

    @Test
    void migrationRunnerAndRenderJobArePresent() throws IOException {
        Path runner = Path.of("scripts", "run-migrations.sh");
        Path job = Path.of("..", "render-migration.yaml");
        Path preflight = Path.of("database", "migration-validation", "preflight.sql");
        assertThat(runner).exists();
        assertThat(job).exists();
        assertThat(preflight).exists();
        assertThat(Files.readString(runner)).contains("GET_LOCK", "sha256sum", "8.4.*");
        assertThat(Files.readString(job)).contains("type: job", "run-migrations.sh");
    }

    @Test
    void renderBlueprintDoesNotOverrideHibernateMode() throws IOException {
        Path render = Path.of("..", "render.yaml");
        if (!Files.exists(render)) return;
        String blueprint = Files.readString(render);
        assertThat(blueprint).doesNotContain("HIBERNATE_DDL_AUTO");
    }
}
