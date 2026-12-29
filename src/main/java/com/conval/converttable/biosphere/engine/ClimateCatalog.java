package com.conval.converttable.biosphere.engine;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** Immutable datapack-generation view shared by the core, guide and lens. */
public final class ClimateCatalog {
  public record Family(List<String> bands, Map<String, String> roles) {}

  public record Member(
      String biome,
      String key,
      String family,
      String slate,
      String anchor,
      List<String> specimens) {}

  public record Pool(String terrain, String site, List<Member> members) {}

  public record Ore(
      String biome, String feature, String host, int minY, int maxY, String harvest, int cost) {}

  private final Map<String, Pool> pools;
  private final Map<String, Family> families;
  private final Map<String, Member> biomes;
  private final Map<String, String> slates;
  private final List<Ore> ores;

  public Map<String, Pool> pools() {
    return pools;
  }

  public Map<String, Member> biomes() {
    return biomes;
  }

  public Map<String, String> slates() {
    return slates;
  }

  public List<Ore> ores() {
    return ores;
  }

  public ClimateCatalog(Reader input) {
    var root = JsonParser.parseReader(input).getAsJsonObject();
    if (!root.get("version").getAsString().equals("frost-biosphere/1"))
      throw new IllegalArgumentException("Unknown biosphere catalog schema");
    var f = new TreeMap<String, Family>();
    for (var e : root.getAsJsonObject("families").entrySet()) {
      var def = e.getValue().getAsJsonObject();
      var roles = new TreeMap<String, String>();
      for (var r : def.getAsJsonObject("target_roles").entrySet())
        if (!r.getValue().isJsonNull()) roles.put(r.getKey(), r.getValue().getAsString());
      var bands =
          def.getAsJsonArray("bands").asList().stream().map(JsonElement::getAsString).toList();
      if (bands.size() != 3) throw new IllegalArgumentException("family bands: " + e.getKey());
      f.put(e.getKey(), new Family(bands, Map.copyOf(roles)));
    }
    families = Map.copyOf(f);
    var sl = new TreeMap<String, String>();
    for (var e : root.getAsJsonObject("slates").entrySet())
      sl.put(e.getKey(), e.getValue().getAsJsonObject().get("id").getAsString());
    slates = Map.copyOf(sl);
    var ps = new TreeMap<String, Pool>();
    var bs = new TreeMap<String, Member>();
    for (var e : root.getAsJsonObject("pools").entrySet()) {
      var obj = e.getValue().getAsJsonObject();
      var members = new ArrayList<Member>();
      var keys = new HashSet<String>();
      for (var row : obj.getAsJsonArray("members")) {
        var r = row.getAsJsonObject();
        var m =
            new Member(
                str(r, "biome"),
                str(r, "key_item"),
                str(r, "family"),
                str(r, "slate"),
                str(r, "anchor"),
                r.getAsJsonArray("specimens").asList().stream()
                    .map(s -> s.getAsJsonObject().get("item").getAsString())
                    .toList());
        if (!families.containsKey(m.family())
            || !slates.containsKey(m.slate())
            || !keys.add(m.key())
            || bs.putIfAbsent(m.biome(), m) != null)
          throw new IllegalArgumentException("Invalid/duplicate biosphere row: " + m.biome());
        members.add(m);
      }
      if (members.isEmpty()) throw new IllegalArgumentException("Empty pool: " + e.getKey());
      ps.put(e.getKey(), new Pool(str(obj, "landform"), str(obj, "site"), List.copyOf(members)));
    }
    pools = Collections.unmodifiableMap(ps);
    biomes = Collections.unmodifiableMap(bs);
    var os = new ArrayList<Ore>();
    for (var entry : root.getAsJsonArray("geology")) {
      var o = entry.getAsJsonObject();
      var y = o.getAsJsonArray("anchor_y_inclusive");
      os.add(
          new Ore(
              str(o, "biome"),
              str(o, "configured_feature"),
              str(o, "host_class"),
              y.get(0).getAsInt(),
              y.get(1).getAsInt(),
              str(o, "harvest"),
              o.get("per_site_cost_W").getAsInt()));
    }
    ores = List.copyOf(os);
    if (biomes.size() < 57 || pools.size() < 16 || slates.size() != 4)
      throw new IllegalArgumentException("Incomplete frozen biosphere catalog");
  }

  private static String str(JsonObject o, String key) {
    return o.get(key).getAsString();
  }

  public Member choose(UUID world, UUID core, String pool, String key, long cursor) {
    var p = Objects.requireNonNull(pools.get(pool), "Unknown pool: " + pool);
    if (!key.isEmpty())
      return p.members().stream()
          .filter(m -> m.key().equals(key))
          .findFirst()
          .orElseThrow(() -> new IllegalArgumentException("Incompatible key: " + key));
    long cycle = Math.floorDiv(cursor, p.members().size());
    int ix = Math.floorMod(cursor, p.members().size());
    var deck = new ArrayList<>(p.members());
    var ranks = new HashMap<String, byte[]>();
    for (var m : deck) {
      String shortId = m.biome().substring(m.biome().indexOf(':') + 1);
      String wire =
          "[\"frost-deck/1\",\""
              + world
              + "/"
              + core
              + "\",\""
              + pool
              + "\","
              + cycle
              + ",\""
              + shortId
              + "\"]";
      ranks.put(m.biome(), digest(wire));
    }
    deck.sort(
        (a, b) -> {
          int r = Arrays.compareUnsigned(ranks.get(a.biome()), ranks.get(b.biome()));
          return r != 0 ? r : a.biome().compareTo(b.biome());
        });
    return deck.get(ix);
  }

  private static byte[] digest(String in) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(in.getBytes(StandardCharsets.US_ASCII));
    } catch (NoSuchAlgorithmException ex) {
      throw new AssertionError(ex);
    }
  }

  /**
   * Null=keep. Outside proven enclosures only noncollectible ash may replace a certified natural
   * bed.
   */
  public String transition(
      String sourceBiome, String targetBiome, String role, String current, boolean closed) {
    var src = biomes.get(sourceBiome);
    var to = biomes.get(targetBiome);
    if (src == null || to == null || role == null) return null;
    var a = families.get(src.family());
    var b = families.get(to.family());
    String wanted = b.roles().get(role);
    if (current.equals(wanted)) return null;
    int differences = 0;
    for (int i = 0; i < 3; i++) if (!a.bands().get(i).equals(b.bands().get(i))) differences++;
    return wanted == null || differences >= 2
        ? "convert_table:litura_andasa"
        : closed ? wanted : null;
  }
}
