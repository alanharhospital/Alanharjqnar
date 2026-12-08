package com.example.domain.clinical.model

import com.example.core.clinical.ClinicalTopicFamily
import org.json.JSONObject

/** One branch of a decision node: the label shown on the button and the node it leads to. */
data class DecisionOption(
    val label: String,
    val target: String,
    /** Inferred yes/no flavour, used only to colour the button; never to change routing. */
    val isAffirmative: Boolean = false
) {
    val isNegative: Boolean
        get() = label.trim().let { trimmed ->
            trimmed.startsWith("لا") || trimmed.startsWith("No", ignoreCase = true) ||
                trimmed.startsWith("غير", ignoreCase = true)
        }
}

/**
 * A single step of a clinical algorithm.
 *
 * A node is either:
 *  - a **question** node (has [options]) → the clinician picks a branch, or
 *  - a **terminal** node ([isTerminal] = true) → the emergency action in [actionAr] is the outcome.
 */
data class DecisionNode(
    val id: String,
    val question: String = "",
    val options: List<DecisionOption> = emptyList(),
    val isTerminal: Boolean = false,
    val actionAr: String = "",
    val actionEn: String = ""
) {
    val isQuestion: Boolean get() = !isTerminal && options.isNotEmpty()

    fun action(isArabic: Boolean): String = if (isArabic) {
        actionAr.ifBlank { actionEn }
    } else {
        actionEn.ifBlank { actionAr }
    }

    companion object {
        fun fromJson(id: String, json: JSONObject): DecisionNode {
            val optionsJson = json.optJSONArray("options")
            val options = if (optionsJson == null) emptyList() else buildList {
                for (index in 0 until optionsJson.length()) {
                    val item = optionsJson.optJSONObject(index) ?: continue
                    val label = item.firstString("label", "text", "option")
                    val target = item.firstString("target", "next", "goto", "node")
                    if (target.isBlank()) continue
                    add(
                        DecisionOption(
                            label = label,
                            target = target,
                            isAffirmative = label.startsWith("نعم") || label.startsWith("Yes", ignoreCase = true)
                        )
                    )
                }
            }
            val terminal = json.firstBoolean("isTerminal", "is_terminal", "terminal", default = options.isEmpty())
            return DecisionNode(
                id = id,
                question = json.firstString("question", "prompt", "text"),
                options = options,
                isTerminal = terminal,
                actionAr = json.firstString("actionAr", "action_ar", "action", "recommendation"),
                actionEn = json.firstString("actionEn", "action_en")
            )
        }
    }
}

/**
 * EXTENDED CLINICAL VAULTS — an interactive emergency algorithm from
 * `assets/clinical_vaults/clinical_decision_trees_vault.json` → `algorithms[]`.
 */
data class ClinicalDecisionTree(
    val treeId: String,
    val titleAr: String,
    val entryNode: String,
    val nodes: Map<String, DecisionNode>,
    val titleEn: String = "",
    val family: ClinicalTopicFamily = ClinicalTopicFamily.UNKNOWN
) {
    fun title(isArabic: Boolean): String = if (isArabic) {
        titleAr.ifBlank { titleEn }
    } else {
        titleEn.ifBlank { titleAr }
    }

    /** First node to render; falls back to the first declared node when [entryNode] is missing. */
    fun startNode(): DecisionNode? =
        nodes[entryNode] ?: nodes.entries.firstOrNull { it.value.isQuestion }?.value

    fun node(id: String): DecisionNode? = nodes[id]

    /** Resolves a user choice, tolerant of an unknown/mistyped target. */
    fun advance(from: DecisionNode, optionIndex: Int): DecisionNode? {
        val option = from.options.getOrNull(optionIndex) ?: return null
        return nodes[option.target]
    }

    /** Breadth of the walkable graph — used by the UI to show "step X of Y". */
    val questionCount: Int get() = nodes.values.count { it.isQuestion }

    /** Deep link used by the emergency shortcut card. */
    companion object {
        const val ACUTE_CHEST_PAIN_TRIAGE = "ACUTE_CHEST_PAIN_TRIAGE"

        fun fromJson(json: JSONObject): ClinicalDecisionTree {
            val treeId = json.firstString("treeId", "tree_id", "id")
            val nodesJson = json.optJSONObject("nodes")
            val nodes = LinkedHashMap<String, DecisionNode>()
            if (nodesJson != null) {
                val keys = nodesJson.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val nodeJson = nodesJson.optJSONObject(key) ?: continue
                    nodes[key] = DecisionNode.fromJson(key, nodeJson)
                }
            }
            val titleAr = json.firstString("titleAr", "title_ar")
            val titleEn = json.firstString("titleEn", "title_en")
            return ClinicalDecisionTree(
                treeId = treeId,
                titleAr = titleAr,
                entryNode = json.firstString("entryNode", "entry_node", "start"),
                nodes = nodes,
                titleEn = titleEn,
                family = inferVaultFamily(treeId, titleAr, titleEn)
            )
        }
    }
}
