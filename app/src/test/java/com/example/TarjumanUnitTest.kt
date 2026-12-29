package com.example

import com.example.data.importer.NaturalOrderComparator
import org.junit.Assert.assertEquals
import org.junit.Test

class TarjumanUnitTest {

    @Test
    fun naturalOrderComparator_sortsComicPagesNumerically() {
        val raw = listOf("page_10.jpg", "page_2.jpg", "page_1.jpg", "page_20.jpg", "page_3.jpg")
        val sorted = raw.sortedWith(NaturalOrderComparator)
        assertEquals(
            listOf("page_1.jpg", "page_2.jpg", "page_3.jpg", "page_10.jpg", "page_20.jpg"),
            sorted
        )
    }
}
