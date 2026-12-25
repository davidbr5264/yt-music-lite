package com.example.ytmlite.data

import java.util.Collections

/** A small thread-safe map that forgets the least recently used entry when full. */
class LruMap<K, V>(private val capacity: Int) {
    private val map: MutableMap<K, V> = Collections.synchronizedMap(
        object : LinkedHashMap<K, V>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean =
                size > capacity
        }
    )

    operator fun get(key: K): V? = map[key]

    operator fun set(key: K, value: V) {
        map[key] = value
    }
}
