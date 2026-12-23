package com.osler.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTextTest {
    @Test
    fun normalize_stripsHtmlAndPunctuation() {
        assertEquals("hello world 123", SearchText.normalize("<b>Hello</b>, world! 123"))
    }

    @Test
    fun tokens_filtersShortAndDedupes() {
        assertEquals(listOf("heart", "failure"), SearchText.tokens("heart a failure heart"))
    }

    @Test
    fun snippet_centersOnMatch() {
        val body = "This is a long introduction. Acute myocardial infarction presents with chest pain and ECG changes."
        val s = SearchText.snippet(body, listOf("myocardial"))
        assertTrue(s.contains("myocardial"))
        assertTrue(s.length <= 190)
    }

    @Test
    fun score_prefersTitleAndSpecialty() {
        val q = "asthma"
        val tokens = SearchText.tokens(q)
        val title = SearchText.score(tokens, "asthma exacerbation", "lung disease", "resp", "pulmonology", q)
        val bodyOnly = SearchText.score(tokens, "lung disease", "asthma exacerbation", "resp", "pulmonology", q)
        val specialty = SearchText.score(tokens, "lung disease", "breathing", "resp", "asthma", q)
        assertTrue(title > bodyOnly)
        assertTrue(specialty > bodyOnly)
    }
}
