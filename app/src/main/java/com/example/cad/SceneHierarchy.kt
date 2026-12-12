package com.example.cad

import com.example.data.CadKind
import com.example.data.CadObjectDescriptor

enum class OutlinerFilter(val label: String) {
    ALL("All"),
    PRIMITIVES("Primitives"),
    LIGHTS("Lights"),
    GROUPS("Groups"),
}

data class OutlinerRow(
    val obj: CadObjectDescriptor,
    val depth: Int,
    val childCount: Int,
    val effectiveVisible: Boolean,
    val effectiveLocked: Boolean,
    val hasChildren: Boolean,
)

object SceneHierarchy {

    fun isEffectivelyVisible(
        obj: CadObjectDescriptor,
        byId: Map<String, CadObjectDescriptor>,
    ): Boolean {
        if (!obj.visible) return false
        var parentKey = obj.parentId
        val visited = HashSet<String>(8)
        visited.add(obj.objId)
        while (parentKey != null && parentKey !in visited) {
            visited.add(parentKey)
            val parent = byId[parentKey] ?: break
            if (!parent.visible) return false
            parentKey = parent.parentId
        }
        return true
    }

    fun isEffectivelyLocked(
        obj: CadObjectDescriptor,
        byId: Map<String, CadObjectDescriptor>,
    ): Boolean {
        if (obj.locked) return true
        var parentKey = obj.parentId
        val visited = HashSet<String>(8)
        visited.add(obj.objId)
        while (parentKey != null && parentKey !in visited) {
            visited.add(parentKey)
            val parent = byId[parentKey] ?: break
            if (parent.locked) return true
            parentKey = parent.parentId
        }
        return false
    }

    fun depthOf(
        obj: CadObjectDescriptor,
        byId: Map<String, CadObjectDescriptor>,
    ): Int {
        var depth = 0
        var parentKey = obj.parentId
        val visited = HashSet<String>(8)
        visited.add(obj.objId)
        while (parentKey != null && parentKey !in visited) {
            visited.add(parentKey)
            val parent = byId[parentKey] ?: break
            if (parent.kind == CadKind.GROUP) {
                depth += 1
            }
            parentKey = parent.parentId
        }
        return depth
    }

    fun descendantIds(
        groupId: String,
        objects: List<CadObjectDescriptor>,
    ): Set<String> {
        val childrenByParent = objects.groupBy { it.parentId }
        val result = LinkedHashSet<String>()
        val queue = ArrayDeque<String>()
        queue.add(groupId)
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            for (child in childrenByParent[cur].orEmpty()) {
                if (result.add(child.objId)) {
                    queue.add(child.objId)
                }
            }
        }
        return result
    }

    fun wouldCreateCycle(
        nodeId: String,
        targetParentId: String?,
        byId: Map<String, CadObjectDescriptor>,
    ): Boolean {
        if (targetParentId == null) return false
        if (targetParentId == nodeId) return true
        var cur: String? = targetParentId
        val visited = HashSet<String>(8)
        while (cur != null && cur !in visited) {
            visited.add(cur)
            if (cur == nodeId) return true
            cur = byId[cur]?.parentId
        }
        return false
    }

    fun matchesFilter(obj: CadObjectDescriptor, filter: OutlinerFilter): Boolean = when (filter) {
        OutlinerFilter.ALL -> true
        OutlinerFilter.PRIMITIVES -> obj.kind.isGeometryKind
        OutlinerFilter.LIGHTS -> obj.kind == CadKind.LIGHT
        OutlinerFilter.GROUPS -> obj.kind == CadKind.GROUP
    }

    fun flattenTree(
        objects: List<CadObjectDescriptor>,
        filter: OutlinerFilter = OutlinerFilter.ALL,
        query: String = "",
    ): List<OutlinerRow> {
        if (objects.isEmpty()) return emptyList()
        val byId = objects.associateBy { it.objId }
        val groupIds = objects.filter { it.kind == CadKind.GROUP }.map { it.objId }.toSet()

        val childrenMap = LinkedHashMap<String?, MutableList<CadObjectDescriptor>>()
        for (obj in objects) {
            val validParent = obj.parentId?.takeIf { it in groupIds && it != obj.objId }
            childrenMap.getOrPut(validParent) { mutableListOf() }.add(obj)
        }

        val trimmedQuery = query.trim().lowercase()
        val isFiltered = filter != OutlinerFilter.ALL || trimmedQuery.isNotEmpty()

        val rows = ArrayList<OutlinerRow>(objects.size)
        val visited = HashSet<String>(objects.size)

        if (!isFiltered) {
            fun markCollapsedDescendants(groupId: String) {
                for (child in childrenMap[groupId].orEmpty()) {
                    if (visited.add(child.objId) && child.kind == CadKind.GROUP) {
                        markCollapsedDescendants(child.objId)
                    }
                }
            }

            fun walk(parentKey: String?, depth: Int) {
                val children = childrenMap[parentKey].orEmpty()
                for (obj in children) {
                    if (!visited.add(obj.objId)) continue
                    val directChildren = childrenMap[obj.objId].orEmpty()
                    val row = OutlinerRow(
                        obj = obj,
                        depth = depth,
                        childCount = directChildren.size,
                        effectiveVisible = isEffectivelyVisible(obj, byId),
                        effectiveLocked = isEffectivelyLocked(obj, byId),
                        hasChildren = directChildren.isNotEmpty(),
                    )
                    rows.add(row)
                    if (obj.kind == CadKind.GROUP) {
                        if (!obj.collapsed) {
                            walk(obj.objId, depth + 1)
                        } else {
                            markCollapsedDescendants(obj.objId)
                        }
                    }
                }
            }
            walk(null, 0)
            // Safety pass in case any cyclic orphan exists
            for (obj in objects) {
                if (obj.objId !in visited) {
                    val directChildren = childrenMap[obj.objId].orEmpty()
                    rows.add(
                        OutlinerRow(
                            obj = obj,
                            depth = 0,
                            childCount = directChildren.size,
                            effectiveVisible = isEffectivelyVisible(obj, byId),
                            effectiveLocked = isEffectivelyLocked(obj, byId),
                            hasChildren = directChildren.isNotEmpty(),
                        )
                    )
                }
            }
            return rows
        }

        // Filtered or searched view: show matching items while preserving depth hint
        for (obj in objects) {
            val matchesCat = matchesFilter(obj, filter)
            val matchesQuery = trimmedQuery.isEmpty() ||
                obj.name.lowercase().contains(trimmedQuery) ||
                obj.kind.label.lowercase().contains(trimmedQuery)
            if (matchesCat && matchesQuery) {
                val directChildren = childrenMap[obj.objId].orEmpty()
                rows.add(
                    OutlinerRow(
                        obj = obj,
                        depth = if (filter == OutlinerFilter.ALL) depthOf(obj, byId) else 0,
                        childCount = directChildren.size,
                        effectiveVisible = isEffectivelyVisible(obj, byId),
                        effectiveLocked = isEffectivelyLocked(obj, byId),
                        hasChildren = directChildren.isNotEmpty(),
                    )
                )
            }
        }
        return rows
    }

    fun groupCentroid(
        groupId: String,
        objects: List<CadObjectDescriptor>,
        meshes: Map<String, CadMesh>,
    ): Vec3 {
        val descIds = descendantIds(groupId, objects)
        val centers = descIds.mapNotNull { id ->
            val obj = objects.firstOrNull { it.objId == id } ?: return@mapNotNull null
            if (obj.kind == CadKind.GROUP) null
            else meshes[id]?.center ?: Vec3(obj.posX, obj.posY, obj.posZ)
        }
        if (centers.isEmpty()) {
            val g = objects.firstOrNull { it.objId == groupId }
            return if (g != null) Vec3(g.posX, g.posY, g.posZ) else Vec3.ZERO
        }
        return centers.fold(Vec3.ZERO) { acc, c -> acc + c } / centers.size.toFloat()
    }
}
