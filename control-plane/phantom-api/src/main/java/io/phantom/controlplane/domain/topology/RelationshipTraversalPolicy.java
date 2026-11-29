package io.phantom.controlplane.domain.topology;

import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.RelationshipCategory;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Explicit relationship traversal policy for Digital Twin dependency intelligence.
 * Distinguishes runtime dependencies, storage, hosting, and routing from structural
 * ownership and replication so edges are never blindly treated as identical.
 */
public final class RelationshipTraversalPolicy {

    private static final Map<RelationshipType, RelationshipCategory> CATEGORY_MAP = buildCategories();

    private final Set<RelationshipType> allowedTypes;

    private RelationshipTraversalPolicy(Set<RelationshipType> allowedTypes) {
        this.allowedTypes = allowedTypes.isEmpty()
                ? EnumSet.noneOf(RelationshipType.class)
                : EnumSet.copyOf(allowedTypes);
    }

    /**
     * Builds a traversal policy from optional caller filters and ownership inclusion flag.
     * By default, structural OWNERSHIP (OWNS) and REPLICATION (REPLICATES_TO) are excluded
     * from runtime impact propagation unless explicitly requested.
     */
    public static RelationshipTraversalPolicy resolve(
            Set<RelationshipType> explicitFilters,
            Boolean includeOwnership
    ) {
        if (explicitFilters != null && !explicitFilters.isEmpty()) {
            return new RelationshipTraversalPolicy(explicitFilters);
        }
        EnumSet<RelationshipType> defaults = EnumSet.of(
                RelationshipType.DEPENDS_ON,
                RelationshipType.CALLS,
                RelationshipType.CONNECTS_TO,
                RelationshipType.READS_FROM,
                RelationshipType.WRITES_TO,
                RelationshipType.PUBLISHES_TO,
                RelationshipType.CONSUMES_FROM,
                RelationshipType.STORES_IN,
                RelationshipType.BACKED_BY,
                RelationshipType.HOSTED_ON,
                RelationshipType.ROUTES_TO
        );
        if (Boolean.TRUE.equals(includeOwnership)) {
            defaults.add(RelationshipType.OWNS);
        }
        return new RelationshipTraversalPolicy(defaults);
    }

    public boolean allows(RelationshipType type) {
        return type != null && allowedTypes.contains(type);
    }

    public static RelationshipCategory categorize(RelationshipType type) {
        return CATEGORY_MAP.getOrDefault(type, RelationshipCategory.DEPENDENCY);
    }

    private static Map<RelationshipType, RelationshipCategory> buildCategories() {
        EnumMap<RelationshipType, RelationshipCategory> map = new EnumMap<>(RelationshipType.class);
        map.put(RelationshipType.DEPENDS_ON, RelationshipCategory.DEPENDENCY);
        map.put(RelationshipType.CALLS, RelationshipCategory.DEPENDENCY);
        map.put(RelationshipType.CONNECTS_TO, RelationshipCategory.DEPENDENCY);
        map.put(RelationshipType.READS_FROM, RelationshipCategory.DEPENDENCY);
        map.put(RelationshipType.WRITES_TO, RelationshipCategory.DEPENDENCY);
        map.put(RelationshipType.PUBLISHES_TO, RelationshipCategory.DEPENDENCY);
        map.put(RelationshipType.CONSUMES_FROM, RelationshipCategory.DEPENDENCY);
        map.put(RelationshipType.STORES_IN, RelationshipCategory.STORAGE);
        map.put(RelationshipType.BACKED_BY, RelationshipCategory.STORAGE);
        map.put(RelationshipType.HOSTED_ON, RelationshipCategory.HOSTING);
        map.put(RelationshipType.ROUTES_TO, RelationshipCategory.ROUTING);
        map.put(RelationshipType.OWNS, RelationshipCategory.OWNERSHIP);
        map.put(RelationshipType.REPLICATES_TO, RelationshipCategory.REPLICATION);
        return Map.copyOf(map);
    }
}
