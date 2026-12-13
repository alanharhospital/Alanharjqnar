package com.example.domain.clinical.model

import org.json.JSONObject

/**
 * Deterministic clinical knowledge-graph node.
 *
 * The layer is deliberately flat: every node is a string id plus a coarse [type], so an
 * `activeNodeIds` list coming from the UI can be resolved against an O(1) adjacency index
 * instead of scanning the whole graph.
 */
data class GraphNode(
    val id: String,
    val label: String,
    val type: String,
    val source: String = "LEXICON",
    /** Canonical syndrome this node belongs to, when the node is disease-anchored. */
    val syndromeId: String = ""
) {
    val isDisease: Boolean get() = type.equals(TYPE_DISEASE, ignoreCase = true)
    val isSymptom: Boolean get() = type.equals(TYPE_SYMPTOM, ignoreCase = true)

    companion object {
        const val TYPE_DISEASE = "DISEASE"
        const val TYPE_SYMPTOM = "SYMPTOM"
        const val TYPE_SPECIALTY = "SPECIALTY"
        const val TYPE_CLUSTER = "CLUSTER"
    }
}

/**
 * Directed edge. [condition] holds the surface phrase that activates the edge (an alias, a
 * triad fragment or an explicit rule), [weight] is expressed in points so weighted match
 * percentages stay integers.
 */
data class GraphEdge(
    val from: String,
    val to: String,
    val condition: String = "",
    val weight: Int = 1
)

/** Immutable graph snapshot: index maps are built once, so traversal never linear-scans. */
data class ClinicalGraphModel(
    val graphId: String,
    val nodes: List<GraphNode>,
    val edges: List<GraphEdge>
) {
    val nodeById: Map<String, GraphNode> by lazy { nodes.associateBy { it.id } }
    val outgoing: Map<String, List<GraphEdge>> by lazy { edges.groupBy { it.from } }
    val incoming: Map<String, List<GraphEdge>> by lazy { edges.groupBy { it.to } }
    val diseaseNodes: List<GraphNode> by lazy { nodes.filter { it.isDisease } }

    fun node(id: String): GraphNode? = nodeById[id]

    /** Weighted match between an activated node set and one disease node. */
    data class GraphDiseaseMatch(
        val syndromeId: String,
        val nameEn: String,
        val nameAr: String,
        val matchedNodeIds: List<String>,
        val matchedConditions: List<String>,
        val score: Double,
        val matchPercentage: Int,
        val sortedMatchKeys: List<String> = emptyList()
    ) {
        val isReliable: Boolean get() = matchPercentage >= 50
    }

    companion object {
        const val ANDROID_ASSET = "clinical_vaults/clinical_knowledge_graph_engine.json"
        const val SCHEMA_VERSION = "1.0_DERIVED_GRAPH"

        /**
         * Parses an explicit graph document. The directive's canonical shape is
         * `{ "nodes": [...], "edges": [...] }`; the parser also accepts the
         * `{"graph": {"nodes": ...}}` nesting and `from/to` spelled `source/target`.
         */
        fun fromJson(json: JSONObject): ClinicalGraphModel {
            val root = json.optJSONObject("graph") ?: json
            val graphId = root.firstString("graphId", "graph_id", "id", default = "CLINICAL_GRAPH")

            val nodesJson = root.optJSONArray("nodes")
            val nodes = buildList {
                if (nodesJson != null) {
                    for (i in 0 until nodesJson.length()) {
                        val item = nodesJson.optJSONObject(i) ?: continue
                        val id = item.firstString("id", "nodeId", "node_id")
                        if (id.isBlank()) continue
                        add(
                            GraphNode(
                                id = id,
                                label = item.firstString("label", "name", "text"),
                                type = item.firstString("type", "kind", default = GraphNode.TYPE_SYMPTOM),
                                source = item.firstString("source", "sourceReference", default = "VAULT"),
                                syndromeId = item.firstString("syndromeId", "syndrome_id", "disease")
                            )
                        )
                    }
                }
            }

            val edgesJson = root.optJSONArray("edges")
            val edges = buildList {
                if (edgesJson != null) {
                    for (i in 0 until edgesJson.length()) {
                        val item = edgesJson.optJSONObject(i) ?: continue
                        val from = item.firstString("from", "source", "src")
                        val to = item.firstString("to", "target", "dst")
                        if (from.isBlank() || to.isBlank()) continue
                        add(
                            GraphEdge(
                                from = from,
                                to = to,
                                condition = item.firstString("condition", "rule", "trigger"),
                                weight = item.optInt("weight", 1).coerceAtLeast(1)
                            )
                        )
                    }
                }
            }
            return ClinicalGraphModel(graphId = graphId, nodes = nodes, edges = edges)
        }
    }
}

/**
 * Deterministic bridge from a graph cluster to an actionable triage surface
 * (decision tree / calculator / mandatory labs).
 */
data class GraphTriageBridgeMapping(
    val mappingId: String,
    val symptomClusterNode: String,
    val primaryTreeId: String,
    val recommendedCalculatorId: String,
    val mandatoryLabRules: List<String>,
    val syndromeId: String = "",
    val labelAr: String = "",
    val labelEn: String = ""
) {
    companion object {
        const val ANDROID_ASSET = "clinical_vaults/graph_clinical_triage_bridge.json"

        fun fromJson(json: JSONObject): GraphTriageBridgeMapping {
            val root = json.optJSONObject("bridge") ?: json
            return GraphTriageBridgeMapping(
                mappingId = root.firstString("mappingId", "mapping_id", "id"),
                symptomClusterNode = root.firstString("symptomClusterNode", "cluster", "node"),
                primaryTreeId = root.firstString("primaryTreeId", "treeId", "tree"),
                recommendedCalculatorId = root.firstString("recommendedCalculatorId", "calculatorId", "calculator"),
                mandatoryLabRules = root.firstStringList("mandatoryLabRules", "labs", "rules"),
                syndromeId = root.firstString("syndromeId", "syndrome_id"),
                labelAr = root.firstString("labelAr", "label_ar"),
                labelEn = root.firstString("labelEn", "label_en")
            )
        }
    }
}
