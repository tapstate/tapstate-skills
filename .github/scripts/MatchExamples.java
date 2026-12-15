import io.tapstate.core.dsl.DslError;
import io.tapstate.core.dsl.DslException;
import io.tapstate.core.dsl.DslParser;
import io.tapstate.core.dsl.MatchFieldsRules;
import io.tapstate.core.dsl.NodeColumns;
import io.tapstate.core.dsl.NodeModelDerivation;
import io.tapstate.core.dsl.NodeModelEvidence;
import io.tapstate.core.model.PipelineResource;
import io.tapstate.core.model.ServeBlock;
import io.tapstate.core.model.SyncElement;
import io.tapstate.core.model.TableRename;
import io.tapstate.core.model.canonical.CanonicalWriter;
import io.tapstate.core.common.TapstateType;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

// Run with the pinned source CLI's libraries. No server, connectors or sample rows are used.
class MatchExamples {
    private static final Path EXAMPLES = Path.of("skills/dsl-authoring/assets/examples");

    public static void main(String[] args) throws IOException {
        var single = read("match-filtered-orders");
        var pipeline = roundTrip(single, "match_fields: [tenant_id, order_no]",
                "create_match_index: true");
        verifyComposite(pipeline);

        var renamedYaml = read("match-renamed-tables");
        var tables = roundTrip(renamedYaml, "live_orders: [order_no]",
                "archive_customers: [id]");
        verifyRenamedTables(tables, renamedYaml);

        var nested = roundTrip(read("match-nested-orders"),
                "key: [order_id, line_no]",
                "match_fields: [tenant_id, order_no]");
        var nestedCanonical = new CanonicalWriter().write(nested);
        assert !nestedCanonical.contains("arrayKey:");
        assert !nestedCanonical.contains("create_match_index:");
        verifyNested(nested);
        roundTrip(read("nested-document"), "arrayKey: [order_id]");

        var fields = "[tenant_id, order_no]";
        reject("serve.sync[0].match_fields", () -> checkSync(single.replace(fields, "[]")));
        reject("serve.sync[0].match_fields", () -> checkSync(single.replace(fields, "[order_no, order_no]")));
        reject("serve.sync[0].write_mode", () -> checkSync(single.replace("upsert", "append")));
        var indexOnly = single.replace("      match_fields: [tenant_id, order_no]\n", "");
        assert !indexOnly.equals(single);
        checkSync(indexOnly);
        reject("serve.sync[0].write_mode", () -> checkSync(indexOnly.replace("upsert", "append")));
        reject("serve.sync[0].match_fields_by_table", () -> checkSync(
                single + "\n      match_fields_by_table: {}"));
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
        var sync = ((ServeBlock.Inline) pipeline.serve()).sync().getFirst();
        assert sync.createsMatchIndex();
        var selected = sync.matchFields();
        assert MatchFieldsRules.validateOutput("target", "orders", selected, output);
        assert !MatchFieldsRules.validateOutput("target", "orders", List.of("order_no"), output);
        assert !MatchFieldsRules.validateOutput("target", "orders", selected.reversed(), output);
        reject("target.orders.match_fields", () ->
                MatchFieldsRules.validateOutput("target", "orders", List.of("external_id"), output));
    }

    private static void verifyRenamedTables(PipelineResource tables, String yaml) {
        var targets = ((ServeBlock.Inline) tables.serve()).sync();
        var live = targets.getFirst();
        var archive = targets.getLast();
        assert live.matchFieldsForTable("live_orders").orElseThrow().equals(List.of("order_no"));
        assert live.matchFieldsForTable("live_customers").orElseThrow().equals(List.of("id"));
        assert archive.matchFieldsForTable("archive_orders").isEmpty();
        assert archive.matchFieldsForTable("archive_customers").orElseThrow().equals(List.of("id"));

        var ordersSource = new NodeModelDerivation.SourceNode("orders", "orders", "src_commerce",
                "orders", "src_commerce.orders", NodeColumns.known(Map.of(
                        "id", "INT64 NOT NULL", "status", "STRING NOT NULL")));
        var customersSource = new NodeModelDerivation.SourceNode("customers", "customers", "src_commerce",
                "customers", "src_commerce.customers", NodeColumns.known(Map.of(
                        "id", "INT64 NOT NULL", "name", "STRING NOT NULL")));
        var idKey = new NodeModelEvidence.SourceIdentity(NodeModelEvidence.Kind.PRIMARY_KEY,
                List.of("id"), true, true);
        var result = NodeModelDerivation.deriveWithEvidence(tables, List.of(ordersSource, customersSource),
                Set.of("src_commerce"), Map.of(), false,
                Map.of("orders", List.of(idKey), "customers", List.of(idKey)));
        var numberedOutput = result.outputs().get("numbered");
        var customersOutput = NodeModelEvidence.source(customersSource, List.of(idKey));
        var outputsBySourceTable = Map.of("orders", numberedOutput, "customers", customersOutput);

        validateTargetOutputs(live, "serve.sync[0]", outputsBySourceTable);
        validateTargetOutputs(archive, "serve.sync[1]", outputsBySourceTable);

        reject("live.live_orders.match_fields", () ->
                MatchFieldsRules.validateOutput("live", "live_orders", List.of("id"), numberedOutput));
        reject("live.live_customers.match_fields", () ->
                MatchFieldsRules.validateOutput("live", "live_customers", List.of("order_no"), customersOutput));

        // Pre-rename table names in match_fields_by_table do not match post-rename physical targets.
        var badOverride = (PipelineResource) new DslParser().parse(yaml.replace("live_orders:", "orders:"));
        var badLive = ((ServeBlock.Inline) badOverride.serve()).sync().getFirst();
        reject("live.orders.match_fields", () ->
                validateTargetOutputs(badLive, "serve.sync[0]", outputsBySourceTable));
    }

    private static void validateTargetOutputs(SyncElement target, String elementPath,
            Map<String, NodeModelEvidence> outputsBySourceTable) {
        MatchFieldsRules.validateElement(target, elementPath);
        var byFinalTable = new LinkedHashMap<String, NodeModelEvidence>();
        for (var entry : outputsBySourceTable.entrySet()) {
            byFinalTable.put(TableRename.apply(entry.getKey(), target.rename()), entry.getValue());
        }
        var node = target.id() != null ? target.id() : elementPath;
        if (target.matchFieldsByTable() != null) {
            for (var overrideTable : target.matchFieldsByTable().keySet()) {
                if (!byFinalTable.containsKey(overrideTable)) {
                    throw MatchFieldsRules.unavailableOutput(node, overrideTable,
                            "override does not match any renamed final target table");
                }
            }
        }
        for (var entry : byFinalTable.entrySet()) {
            var selected = target.matchFieldsForTable(entry.getKey());
            if (selected.isPresent()) {
                assert MatchFieldsRules.validateOutput(node, entry.getKey(), selected.get(), entry.getValue());
            }
        }
    }

    private static void verifyNested(PipelineResource nested) {
        var target = ((ServeBlock.Inline) nested.serve()).sync().getFirst();
        MatchFieldsRules.validateElement(target, "serve.sync[0]");
        var orders = new NodeModelDerivation.SourceNode("orders", "orders", "src_commerce",
                "orders", "src_commerce.orders", NodeColumns.known(Map.of(
                        "id", "INT64 NOT NULL",
                        "tenant_id", "INT64 NOT NULL",
                        "order_no", "STRING NOT NULL")));
        var items = new NodeModelDerivation.SourceNode("order_items", "order_items", "src_commerce",
                "order_items", "src_commerce.order_items", NodeColumns.known(Map.of(
                        "order_id", "INT64 NOT NULL",
                        "line_no", "INT64 NOT NULL",
                        "sku", "STRING NOT NULL")));
        var ordersPk = new NodeModelEvidence.SourceIdentity(NodeModelEvidence.Kind.PRIMARY_KEY,
                List.of("id"), true, true);
        var ordersBusinessKey = new NodeModelEvidence.SourceIdentity(NodeModelEvidence.Kind.UNIQUE_INDEX,
                List.of("tenant_id", "order_no"), true, true);
        var itemsPk = new NodeModelEvidence.SourceIdentity(NodeModelEvidence.Kind.PRIMARY_KEY,
                List.of("order_id", "line_no"), true, true);
        var result = NodeModelDerivation.deriveWithEvidence(nested, List.of(orders, items),
                Set.of("src_commerce"), Map.of(), false,
                Map.of("orders", List.of(ordersPk, ordersBusinessKey),
                        "order_items", List.of(itemsPk)));
        var output = result.outputs().get("assembled");
        var renderedItems = output.fields().get("items");
        assert renderedItems != null && renderedItems.type() == TapstateType.ARRAY
                && renderedItems.presence() == NodeModelEvidence.Presence.REQUIRED : renderedItems;
        for (var field : target.matchFields()) {
            var evidence = output.fields().get(field);
            assert evidence != null && evidence.presence() == NodeModelEvidence.Presence.REQUIRED
                    && evidence.nullability() == NodeModelEvidence.Nullability.NON_NULL : field;
        }
        assert MatchFieldsRules.validateOutput("target", "orders", target.matchFields(), output);
        assert MatchFieldsRules.validateOutput("target", "orders", List.of("id"), output);
        assert !MatchFieldsRules.validateOutput("target", "orders", List.of("order_no"), output);
        assert !MatchFieldsRules.validateOutput("target", "orders", target.matchFields().reversed(), output);
        reject("target.orders.match_fields", () ->
                MatchFieldsRules.validateOutput("target", "orders", List.of("order_id", "line_no"), output));
        reject("target.orders.match_fields", () ->
                MatchFieldsRules.validateOutput("target", "orders", List.of("items"), output));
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
