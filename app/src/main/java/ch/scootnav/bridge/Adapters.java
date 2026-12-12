package ch.scootnav.bridge;

import java.util.Arrays;
import java.util.List;

/** Provider registry. Every supported app is just one entry; nothing else in the pipeline is provider-specific. */
final class Adapters {
 static final MapsAdapter GOOGLE_MAPS = new GoogleMapsAdapter();
 // Step 2: add Waze, Komoot and OsmAnd adapters here once their notification format is captured.
 static final List<MapsAdapter> ALL = Arrays.asList(GOOGLE_MAPS);

 static MapsAdapter forPackage(String packageName) {
  if (packageName == null) return null;
  for (MapsAdapter adapter : ALL) if (adapter.packageName().equals(packageName)) return adapter;
  return null;
 }

 static boolean handles(String packageName) {
  return forPackage(packageName) != null;
 }

 private Adapters() {}
}
