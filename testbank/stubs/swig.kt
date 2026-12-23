package org.libtorrent4j.swig
class torrent_flags_t
class V(val i:Int){ fun swigValue()=i }
object settings_pack { object bool_types { val enable_dht=V(0);val enable_lsd=V(0);val announce_to_all_trackers=V(0);val announce_to_all_tiers=V(0) }
 object string_types { val dht_bootstrap_nodes=V(0) }
 object int_types { val active_downloads=V(0);val active_limit=V(0);val connection_speed=V(0);val torrent_connect_boost=V(0);val max_out_request_queue=V(0);val request_timeout=V(0);val peer_connect_timeout=V(0) } }
