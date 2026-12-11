package zone.moddev.mc.realisticdeposits.generation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import zone.moddev.mc.orespawn.api.OreSpawnApi;
import zone.moddev.mc.realisticdeposits.integration.RealisticStrata;

/** Solid, non-ore formation rock, placed after ore and workings in a fresh chunk. */
final class FormationRockPlacement {
	static final ResourceLocation QUARTZ = new ResourceLocation("mineralogy", "vein_quartz");
	static final ResourceLocation KIMBERLITE = new ResourceLocation("mineralogy", "kimberlite");
	private static final Map<WorldServer, Map<Long, List<Slice>>> QUEUE = new WeakHashMap<>();

	private FormationRockPlacement() { }

	static Material marker(WorldServer world, ResourceLocation id) {
		if (!Block.REGISTRY.containsKey(id)) return null;
		return OreSpawnApi.getActiveProfile(world.getMinecraftServer())
				.filter(profile -> "geome".equals(profile.geologyMode())
						&& profile.selectedTemplate().filter(RealisticStrata.ID::equals).isPresent())
				.map(profile -> new Material(world, Block.REGISTRY.getObject(id).getDefaultState(), profile.toJson()))
				.orElse(null);
	}

	static final class Material {
		final IBlockState block;
		final Set<IBlockState> hosts = new HashSet<>();

		Material(WorldServer world, IBlockState block, JsonObject profile) {
			this.block = block;
			for (JsonObject material : NaturalFormationHosts.materials(profile)) {
				if (!material.has("block")) continue;
				ResourceLocation key = new ResourceLocation(material.get("block").getAsString());
				if (!Block.REGISTRY.containsKey(key)) continue;
				Block host = Block.REGISTRY.getObject(key);
				int meta = material.has("metadata") ? material.get("metadata").getAsInt() : 0;
				IBlockState state = host.getStateFromMeta(meta);
				if (host.isReplaceableOreGen(state, world, BlockPos.ORIGIN,
						candidate -> candidate.getBlock() == Blocks.STONE)) hosts.add(state);
			}
			JsonObject rocks = profile.getAsJsonObject("rocks");
			if (rocks == null) return;
			for (Map.Entry<String, JsonElement> entry : rocks.entrySet()) {
				if (!entry.getValue().isJsonObject()) continue;
				JsonObject rock = entry.getValue().getAsJsonObject();
				if (!rock.has("ore_replaceable") || !rock.get("ore_replaceable").getAsBoolean()
						|| (rock.has("enabled") && !rock.get("enabled").getAsBoolean())) continue;
				ResourceLocation host = new ResourceLocation(rock.has("block") ? rock.get("block").getAsString() : entry.getKey());
				int meta = rock.has("metadata") ? rock.get("metadata").getAsInt() : 0;
				if (!Block.REGISTRY.containsKey(host)) continue;
				Block hostBlock = Block.REGISTRY.getObject(host);
				if (hostBlock != Blocks.STONE && !"mineralogy".equals(host.getResourceDomain())) continue;
				IBlockState hostState = hostBlock.getStateFromMeta(meta);
				// Only exchange blocks that already behave like these new rocks
				// under vanilla cross-chunk decoration. Chalk, chert, rock salt,
				// and other resistant strata are not safe to exchange.
				if (hostBlock.isReplaceableOreGen(hostState, world, BlockPos.ORIGIN,
						candidate -> candidate.getBlock() == Blocks.STONE)) hosts.add(hostState);
			}
		}
	}

	static void offer(WorldServer world, long key, Slice slice) {
		if (slice == null || slice.size == 0) return;
		Map<Long, List<Slice>> pending = QUEUE.computeIfAbsent(world, unused -> new LinkedHashMap<>());
		pending.computeIfAbsent(key, unused -> new ArrayList<>()).add(slice);
		if (pending.size() > 128) pending.remove(pending.keySet().iterator().next());
	}

	static List<Slice> take(WorldServer world, long key) {
		Map<Long, List<Slice>> pending = QUEUE.get(world);
		List<Slice> slices = pending == null ? null : pending.remove(key);
		return slices == null ? Collections.emptyList() : slices;
	}

	static void unload(WorldServer world) { QUEUE.remove(world); }

	static void place(WorldServer world, Chunk chunk, List<Slice> slices) {
		if (slices.isEmpty()) return;
		List<int[]> structures = CoalStructureProtection.inChunk(chunk.xPosition, chunk.zPosition);
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
		boolean modified = false;
		for (Slice slice : slices) {
			for (int i = 0; i < slice.size; i++) {
				int cell = slice.cells[i];
				int localX = cell & 15, localZ = cell >>> 4 & 15, y = cell >>> 8 & 255;
				int cover = cell >>> 16;
				int x = (chunk.xPosition << 4) + localX, z = (chunk.zPosition << 4) + localZ;
				if (y > chunk.getHeightValue(localX, localZ) - cover
						|| !world.getWorldBorder().contains(cursor.setPos(x, y, z))
						|| CoalStructureProtection.contains(structures, x, y, z)) continue;
				// An ore, mine cell, or another decorator may have changed the block
				// since the OreSpawn pass. Only the exact verified country rock survives.
				IBlockState current = chunk.getBlockState(cursor);
				if (!current.equals(slice.expected[i]) || current.getBlock().hasTileEntity(current)) continue;
				ExtendedBlockStorage section = sections[y >> 4];
				if (section == null) continue;
				section.set(localX, y & 15, localZ, slice.marker);
				modified = true;
			}
		}
		if (modified) chunk.setChunkModified();
	}

	static final class Slice {
		private final IBlockState marker;
		private int[] cells = new int[64];
		private IBlockState[] expected = new IBlockState[64];
		private int size;

		Slice(IBlockState marker) {
			this.marker = marker;
		}

		void add(int x, int y, int z, IBlockState countryRock, int cover) {
			if (size == cells.length) {
				cells = Arrays.copyOf(cells, size * 2);
				expected = Arrays.copyOf(expected, size * 2);
			}
			cells[size] = cover << 16 | y << 8 | (z & 15) << 4 | (x & 15);
			expected[size++] = countryRock;
		}
	}
}
