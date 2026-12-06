import io.tapstate.core.dsl.DslError;
import io.tapstate.core.dsl.DslException;
import io.tapstate.core.dsl.DslParser;
import io.tapstate.core.dsl.MatchFieldsRules;
import io.tapstate.core.dsl.NodeColumns;
import io.tapstate.core.dsl.NodeModelDerivation;
import io.tapstate.core.dsl.NodeModelEvidence;
import io.tapstate.core.model.PipelineResource;
import io.tapstate.core.model.ServeBlock;
import io.tapstate.core.model.canonical.CanonicalWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

// Run with the pinned source CLI's libraries. No server, connectors or sample rows are used.
class MatchExamples {
    private static final Path EXAMPLES = Path.of("skills/dsl-authoring/assets/examples");

    public static void main(String[] args) throws IOException {
        var single = read("match-filtered-orders");
        var pipeline = roundTrip(single, "match_fields: [tenant_id, order_no]");
        verifyComposite(pipeline);

        var tables = roundTrip(read("match-renamed-tables"), "live_orders: [order_no]",
                "archive_customers: [id]");
        var targets = ((ServeBlock.Inline) tables.serve()).sync();
        var live = targets.getFirst();
        var archive = targets.getLast();
        assert live.matchFieldsForTable("live_orders").orElseThrow().equals(List.of("order_no"));
        assert live.matchFieldsForTable("live_customers").orElseThrow().equals(List.of("id"));
        assert archive.matchFieldsForTable("archive_orders").isEmpty();
        assert archive.matchFieldsForTable("archive_customers").orElseThrow().equals(List.of("id"));

        var nested = roundTrip(read("match-nested-orders"), "key: [item_id]", "match_fields: [order_no]");
        assert !new CanonicalWriter().write(nested).contains("arrayKey:");
        roundTrip(read("nested-document"), "arrayKey: [order_id]");

        var fields = "[tenant_id, order_no]";
        reject("serve.sync[0].match_fields", () -> checkSync(single.replace(fields, "[]")));
        reject("serve.sync[0].match_fields", () -> checkSync(single.replace(fields, "[order_no, order_no]")));
        reject("serve.sync[0].write_mode", () -> checkSync(single.replace("upsert", "append")));
    }

    private static String read(String name) throws IOException {
        return Files.readString(EXAMPLES.resolve(name).resolve("pipeline.tap.yml"));
    }

    private static PipelineResource roundTrip(String yaml, String... fragments) {
        var parser = new DslParser();
        var writer = new CanonicalWriter();
        var canonical = writer.write(parser.parse(yaml));
        for (var fragment : fragments) {
            assert canonical.contains(fragment) : fragment;
        }
        var parsed = (PipelineResource) parser.parse(canonical);
        assert writer.write(parsed).equals(canonical);
        return parsed;
    }

    private static void checkSync(String yaml) {
        var pipeline = (PipelineResource) new DslParser().parse(yaml);
        var target = ((ServeBlock.Inline) pipeline.serve()).sync().getFirst();
        MatchFieldsRules.validateElement(target, "serve.sync[0]");
    }

    private static void verifyComposite(PipelineResource pipeline) {
        var fields = NodeColumns.known(Map.of("tenant_id", "INT64 NOT NULL",
                "external_id", "INT64 NOT NULL", "status", "STRING NOT NULL"));
        var source = new NodeModelDerivation.SourceNode("orders", "orders", "src_commerce",
                "orders", "src_commerce.orders", fields);
        var key = new NodeModelEvidence.SourceIdentity(NodeModelEvidence.Kind.UNIQUE_INDEX,
                List.of("tenant_id", "external_id"), true, true);
        var result = NodeModelDerivation.deriveWithEvidence(pipeline, List.of(source),
                Set.of("src_commerce"), Map.of(), false, Map.of("orders", List.of(key)));
        var output = result.outputs().get("numbered");
        var selected = ((ServeBlock.Inline) pipeline.serve()).sync().getFirst().matchFields();
        MatchFieldsRules.validateOutput("target", "orders", selected, output);
        reject("target.orders.match_fields", () ->
                MatchFieldsRules.validateOutput("target", "orders", List.of("order_no"), output));
        reject("target.orders.match_fields", () ->
                MatchFieldsRules.validateOutput("target", "orders", selected.reversed(), output));
    }

    private static void reject(String path, Runnable action) {
        try {
            action.run();
        } catch (DslException error) {
            assert error.code() == DslError.ILLEGAL_VALUE : error.code();
            assert error.path().equals(path) : error.path();
            return;
        }
        throw new AssertionError("Expected a rejection at " + path);
    }
}
