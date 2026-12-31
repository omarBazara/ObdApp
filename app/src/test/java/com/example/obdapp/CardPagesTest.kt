package com.example.obdapp

import com.example.obdapp.model.CardPages
import com.example.obdapp.model.ObdCatalog
import com.example.obdapp.model.gaugeRange
import org.junit.Assert.*
import org.junit.Test

class CardPagesTest {
    @Test fun savesAndLoads() {
        val pages = listOf(listOf("010D", "010C"), emptyList())
        assertEquals(pages, CardPages.decode(CardPages.encode(pages)))
        assertEquals(CardPages.default, CardPages.decode(null))
    }

    @Test fun limitsPageToFive() {
        var pages = listOf(emptyList<String>())
        listOf("010D", "010C", "0104", "010F", "0105", "015C").forEach { pages = CardPages.set(pages, 0, null, it) }
        assertEquals(5, pages[0].size)
    }

    @Test fun changesAndRemoves() {
        val pages = listOf(listOf("010D"), listOf("010C"))
        assertEquals(listOf("0105"), CardPages.set(pages, 0, 0, "0105")[0])
        assertEquals(listOf(listOf("010D")), CardPages.remove(pages, 1, 0))
        assertEquals(listOf(emptyList<String>()), CardPages.remove(listOf(listOf("010D")), 0, 0))
    }

    @Test fun rangesAreValid() {
        ObdCatalog.specs.keys.forEach { assertTrue(it, gaugeRange(it).first < gaugeRange(it).second) }
    }
}
