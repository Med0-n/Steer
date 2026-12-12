package ch.scootnav.bridge;

/** One navigation provider. Add Waze/Komoot/OsmAnd by implementing this and registering it in Adapters. */
interface MapsAdapter {
 /** Stable identifier used in diagnostics. */
 String id();

 /** Package this adapter understands. */
 String packageName();

 /**
  * Parses one navigation snapshot. Direction must primarily come from structured data
  * (notification icon model), never from a language keyword list.
  */
 MapsNotification.Result parse(NavData data, IconModel.Result icon, long now, java.util.TimeZone zone);
}
