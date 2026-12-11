package zone.moddev.mc.realisticdeposits.geometry;

import java.util.Objects;

/** Order-independent identity shared by every chunk intersecting one deposit. */
public final class DepositIdentity {
	private final long worldSeed;
	private final String dimension;
	private final String definition;
	private final int regionX;
	private final int regionZ;
	private final long salt;
	private final long seed;
	private final int candidateIndex;

	public DepositIdentity(long worldSeed, String dimension, String definition,
			int regionX, int regionZ, long salt) {
		this(worldSeed,dimension,definition,regionX,regionZ,salt,0);
	}

	/** Additional copper sites retain separate identities without changing existing deposits. */
	public DepositIdentity(long worldSeed, String dimension, String definition,
			int regionX, int regionZ, long salt, int candidateIndex) {
		if(candidateIndex<0)throw new IllegalArgumentException("Negative candidate index");
		this.candidateIndex=candidateIndex;
		this.worldSeed = worldSeed;
		this.dimension = Objects.requireNonNull(dimension, "dimension");
		this.definition = Objects.requireNonNull(definition, "definition");
		this.regionX = regionX;
		this.regionZ = regionZ;
		this.salt = salt;
		long mixed = StableHash.combine(worldSeed, StableHash.string(dimension));
		mixed = StableHash.combine(mixed, StableHash.string(definition));
		mixed = StableHash.combine(mixed, regionX);
		mixed = StableHash.combine(mixed, regionZ);
		long original = StableHash.combine(mixed, salt);
		seed = candidateIndex == 0 ? original : StableHash.combine(original,candidateIndex);
	}

	public long worldSeed() { return worldSeed; }
	public String dimension() { return dimension; }
	public String definition() { return definition; }
	public int regionX() { return regionX; }
	public int regionZ() { return regionZ; }
	public long salt() { return salt; }
	public long seed() { return seed; }
	public int candidateIndex() { return candidateIndex; }

	@Override
	public String toString() {
		return definition + "@" + dimension + "/" + regionX + "," + regionZ
				+ (candidateIndex==0 ? "" : "/site"+candidateIndex);
	}
}
