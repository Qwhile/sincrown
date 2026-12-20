package com.sincrown.skill;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import com.sincrown.SinCrown;
import com.sincrown.sin.SinPath;
import com.sincrown.sin.SinType;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

public final class SkillTrees extends SimpleJsonResourceReloadListener {
    private static volatile Map<SinType, Map<String, SkillNode>> trees = Map.of();

    public SkillTrees() {
        super(new Gson(), "skill_trees");
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> resources, ResourceManager manager, ProfilerFiller profiler) {
        var loaded = new EnumMap<SinType, Map<String, SkillNode>>(SinType.class);
        for (var sin : SinType.values()) {
            var key = SinCrown.id(sin.getSerializedName());
            var file = resources.get(key);
            if (file == null) throw new IllegalArgumentException("Missing skill tree " + key);
            var nodes = SkillNode.CODEC.listOf().fieldOf("nodes").codec().parse(JsonOps.INSTANCE, file)
                    .getOrThrow(message -> new IllegalArgumentException(key + ": " + message));
            if (SinPath.get(sin).implemented() && nodes.isEmpty()) {
                throw new IllegalArgumentException("Empty implemented tree " + key);
            }
            loaded.put(sin, validate(nodes));
        }
        trees = Map.copyOf(loaded);
    }

    public static Map<String, SkillNode> validate(List<SkillNode> nodes) {
        var index = new LinkedHashMap<String, SkillNode>();
        Set<Integer> slots = new HashSet<>();
        for (var node : nodes) {
            if (!node.id().matches("[a-z0-9_]+") || index.put(node.id(), node) != null) {
                throw new IllegalArgumentException("Invalid or duplicate skill " + node.id());
            }
            if (node.slot() == 0 ? !node.action().equals("passive")
                    : !slots.add(node.slot()) || !SkillActions.supports(node.action()) || node.cooldown() < 1) {
                throw new IllegalArgumentException("Invalid action, cooldown or conflicting slot: " + node.id());
            }
        }
        var done = new HashSet<String>();
        for (var id : index.keySet()) visit(id, index, new HashSet<>(), done);
        return Map.copyOf(index);
    }

    private static void visit(String id, Map<String, SkillNode> nodes, Set<String> visiting, Set<String> done) {
        if (done.contains(id)) return;
        if (!visiting.add(id)) throw new IllegalArgumentException("Prerequisite cycle at " + id);
        if (!nodes.containsKey(id)) throw new IllegalArgumentException("Unknown prerequisite " + id);
        for (var required : nodes.get(id).prerequisites()) visit(required, nodes, visiting, done);
        visiting.remove(id);
        done.add(id);
    }

    public static Map<String, SkillNode> get(SinType sin) {
        return trees.getOrDefault(sin, Map.of());
    }

    public static Map<SinType, List<SkillNode>> snapshot() {
        var data = new EnumMap<SinType, List<SkillNode>>(SinType.class);
        trees.forEach((key, value) -> data.put(key, List.copyOf(value.values())));
        return Map.copyOf(data);
    }
}
