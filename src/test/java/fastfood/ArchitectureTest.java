package fastfood;

import org.junit.jupiter.api.Test;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.spi.ToolProvider;

import static org.junit.jupiter.api.Assertions.*;

class ArchitectureTest {
    @Test
    void dependenciesRespectContextBoundaries() {
        var output = new StringWriter();
        var writer = new PrintWriter(output);
        var jdeps = ToolProvider.findFirst("jdeps").orElseThrow();
        assertEquals(0, jdeps.run(writer, writer, "-verbose:class", "-filter:none", "target/classes"), output::toString);
        var dependencies = output.toString().lines().map(String::trim)
                .filter(line -> line.startsWith("fastfood.") && line.contains(" -> "))
                .map(line -> line.split("\\s+")).toList();
        assertFalse(dependencies.isEmpty());
        for (String[] row : dependencies) {
            String from = row[0];
            String to = row[2];
            String edge = from + " -> " + to;
            if (from.contains(".domain.") || from.startsWith("fastfood.orders.CustomerOrder")) {
                String domain = from.contains(".domain.")
                        ? from.substring(0, from.indexOf(".domain.") + ".domain.".length())
                        : "fastfood.orders.CustomerOrder";
                boolean standard = to.startsWith("java.") && !to.startsWith("java.sql.");
                assertTrue(standard || to.startsWith("fastfood.shared.") || to.startsWith(domain), edge);
            }
            if (from.endsWith("Controller")) {
                assertFalse(to.contains(".jdbc.") || to.startsWith("java.sql.") || to.contains(".infra."), edge);
            }
            if (from.startsWith("fastfood.purchasing.") && !from.contains(".adapter.")) {
                assertFalse(to.startsWith("fastfood.inventory.") || to.contains(".adapter."), edge);
            }
            if (from.startsWith("fastfood.orders.")) {
                assertFalse(to.startsWith("fastfood.analytics."), edge);
            }
            if (from.startsWith("fastfood.analytics.")) {
                assertFalse(to.startsWith("fastfood.orders."), edge);
            }
        }
        assertTrue(dependencies.stream().anyMatch(row -> row[0].equals("fastfood.analytics.ReportController")
                && row[2].equals("fastfood.analytics.ClickHouseReport")));
    }
}
