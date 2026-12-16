package net.mehvahdjukaar.polytone.content.particle.custom;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;

//optimization that prevents iterating overall particles to  check for occlusion
public class ExclusionGrid {

    private final Long2ObjectOpenHashMap<List<CustomParticleInstance>> cells = new Long2ObjectOpenHashMap<>();
    private final int radius;

    public ExclusionGrid(CustomParticleType type) {
        this.radius = type.exclusionRadius;
        var particleQueue = Minecraft.getInstance().particleEngine.particles.get(type.getParticleGroup());
        if (particleQueue != null) {
            for (var p : particleQueue.particles) {
                if (p instanceof CustomParticleInstance inst && inst.type == type && inst.isAlive()) {
                    add(inst);
                }
            }
        }
    }

    public void add(CustomParticleInstance inst) {
        long key = BlockPos.asLong(Mth.floor(inst.x / radius), Mth.floor(inst.y / radius), Mth.floor(inst.z / radius));
        cells.computeIfAbsent(key, k -> new ArrayList<>()).add(inst);
    }

    public boolean isSpaceTaken(double x, double y, double z) {
        double radiusSquared = radius * radius;
        int cx = Mth.floor(x / radius);
        int cy = Mth.floor(y / radius);
        int cz = Mth.floor(z / radius);
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                for (int k = -1; k <= 1; k++) {
                    List<CustomParticleInstance> cell = cells.get(BlockPos.asLong(cx + i, cy + j, cz + k));
                    if (cell == null) continue;
                    for (var inst : cell) {
                        double distSqrt = Mth.lengthSquared(inst.x - x, inst.y - y, inst.z - z);
                        if (distSqrt < radiusSquared) {
                            if (inst.hasAgeLeft()) {
                                return true;
                            } else {
                                //read but present, kill and make space
                                inst.remove();
                            }
                        }
                    }
                }
            }
        }
        return false;
    }


}
