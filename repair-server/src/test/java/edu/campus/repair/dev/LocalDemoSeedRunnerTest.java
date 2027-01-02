package edu.campus.repair.dev;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 本地演示数据的环境与迁移规则校验。 */
class LocalDemoSeedRunnerTest {
    /** 直接核对仓库中的迁移和规则，防止只测试临时样例而漏交规则文件。 */
    @Test
    void repositoryRulesCoverMigrations() throws IOException {
        int latest;
        try (var files = Files.list(Path.of("src/main/resources/db/migration"))) {
            latest = files.map(path -> path.getFileName().toString())
                    .filter(name -> name.matches("V[0-9]+__.*[.]sql"))
                    .mapToInt(name -> Integer.parseInt(name.substring(1, name.indexOf("__"))))
                    .max().orElseThrow();
        }
        var runner = new LocalDemoSeedRunner(null, null, null, null, null, new ObjectMapper(), true);
        var plans = runner.readPlans(Path.of("dev-seed"), latest);
        var icons = plans.stream().filter(rule -> rule.version() == 4).findFirst().orElseThrow();
        assertThat(icons.action()).isEqualTo("skip");
        assertThat(icons.reason()).isNotBlank();
        var emergency = plans.stream().filter(rule -> rule.version() == 8).findFirst().orElseThrow();
        assertThat(emergency.action()).isEqualTo("skip");
        assertThat(emergency.reason()).isNotBlank();
        var duty = plans.stream().filter(rule -> rule.version() == 9).findFirst().orElseThrow();
        assertThat(duty.action()).isEqualTo("skip");
        assertThat(duty.reason()).isNotBlank();
        var acceptance = plans.stream().filter(rule -> rule.version() == 10).findFirst().orElseThrow();
        assertThat(acceptance.action()).isEqualTo("skip");
        assertThat(acceptance.reason()).isNotBlank();
        var notification = plans.stream().filter(rule -> rule.version() == 11).findFirst().orElseThrow();
        assertThat(notification.action()).isEqualTo("skip");
        assertThat(notification.reason()).isNotBlank();
        var dismissal = plans.stream().filter(rule -> rule.version() == 12).findFirst().orElseThrow();
        assertThat(dismissal.action()).isEqualTo("skip");
        assertThat(dismissal.reason()).isNotBlank();
        var chat = plans.stream().filter(rule -> rule.version() == 13).findFirst().orElseThrow();
        assertThat(chat.action()).isEqualTo("skip");
        assertThat(chat.reason()).isNotBlank();
        var repair = plans.stream().filter(rule -> rule.version() == 14).findFirst().orElseThrow();
        assertThat(repair.action()).isEqualTo("skip");
        assertThat(repair.reason()).isNotBlank();
        var profile = plans.stream().filter(rule -> rule.version() == 15).findFirst().orElseThrow();
        assertThat(profile.action()).isEqualTo("skip");
        assertThat(profile.reason()).isNotBlank();
        var reviews = plans.stream().filter(rule -> rule.version() == 18).findFirst().orElseThrow();
        assertThat(reviews.action()).isEqualTo("skip");
        assertThat(reviews.reason()).isNotBlank();
        var sla = plans.stream().filter(rule -> rule.version() == 19).findFirst().orElseThrow();
        assertThat(sla.action()).isEqualTo("skip");
        assertThat(sla.reason()).isNotBlank();
        var inventory = plans.stream().filter(rule -> rule.version() == 20).findFirst().orElseThrow();
        assertThat(inventory.action()).isEqualTo("skip");
        assertThat(inventory.reason()).isNotBlank();
        var audit = plans.stream().filter(rule -> rule.version() == 21).findFirst().orElseThrow();
        assertThat(audit.action()).isEqualTo("skip");
        assertThat(audit.reason()).isNotBlank();
        var knowledge = plans.stream().filter(rule -> rule.version() == 22).findFirst().orElseThrow();
        assertThat(knowledge.action()).isEqualTo("skip");
        assertThat(knowledge.reason()).isNotBlank();
        for (int version : new int[] {23, 24, 25}) {
            var rule = plans.stream().filter(item -> item.version() == version).findFirst().orElseThrow();
            assertThat(rule.action()).isEqualTo("skip");
            assertThat(rule.reason()).isNotBlank();
        }
    }

    @TempDir Path temp;

    /** 限定本地开发库。 */
    @Test
    void acceptsOnlyLocalRepairMysql() {
        assertThat(LocalDemoSeedRunner.localRepairUrl("jdbc:mysql://127.0.0.1:3306/repair?useSSL=false")).isTrue();
        assertThat(LocalDemoSeedRunner.localRepairUrl("jdbc:mysql://localhost/repair")).isTrue();
        for (String foreign : new String[] {
                "jdbc:h2:mem:repair", "jdbc:mysql://192.0.2.1/repair", "jdbc:mysql://localhost/repair_e2e",
                "jdbc:mysql://localhost:3307/repair", "jdbc:mysql://localhost@192.0.2.1/repair",
                "jdbc:mysql://localhost,remote/repair", "jdbc:mysql:loadbalance://localhost/repair"
        }) {
            assertThat(LocalDemoSeedRunner.localRepairUrl(foreign)).as(foreign).isFalse();
        }
    }

    /** 无标记时不执行补数。 */
    @Test
    void noMarkerNoRulesAcrossSupportedWorkingDirectories() throws IOException {
        Path dir = Files.createDirectories(temp.resolve("repair-server/dev-seed"));
        assertThat(LocalDemoSeedRunner.rulesDirectory(temp)).isNull();
        Files.writeString(dir.resolve(".enabled"), "instance");
        assertThat(LocalDemoSeedRunner.rulesDirectory(temp)).isEqualTo(dir);
        assertThat(LocalDemoSeedRunner.rulesDirectory(dir.getParent())).isEqualTo(dir);
    }

    /** 验证缺失规则会阻断补数。 */
    @Test
    void requiresAnExplicitRuleForEachSuccessfulMigration() throws IOException {
        var runner = new LocalDemoSeedRunner(null, null, null, null, null, new ObjectMapper(), true);
        Files.writeString(temp.resolve("V3__profile_catalogs.json"), "{\"version\":3,\"action\":\"profile-catalogs\"}");
        assertThat(runner.readPlans(temp, 3)).hasSize(1);
        assertThatThrownBy(() -> runner.readPlans(temp, 4)).isInstanceOf(IllegalStateException.class);
        Files.writeString(temp.resolve("V4__no_fixtures.json"), "{\"version\":4,\"action\":\"skip\",\"reason\":\"index only\"}");
        assertThat(runner.readPlans(temp, 4)).extracting(LocalDemoSeedRunner.Rule::version).containsExactly(3, 4);
    }
}
