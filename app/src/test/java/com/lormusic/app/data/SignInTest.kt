package com.lormusic.app.data

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SignInTest {
    private val s = SignIn("abcdefghij_-klmnopqrst", "secret", Platform.GOOGLE, "https://x.y", 1000)
    @Test fun `the way back is taken only for the sign-in of this phone`() {
        fun code(a: String?) = SignIn.code(a, s.id)
        assert(code("akehook://auth?login=${s.id}&code=AbC_-123") == "AbC_-123")
        for (bad in listOf(null, "", "akehook://auth", "akehook://auth?login=other&code=AbC_-123", "akehook://auth?login=${s.id}", "akehook://auth?login=${s.id}&code=a b", "https://auth?login=${s.id}&code=AbC_-123", "akehook://other?login=${s.id}&code=AbC_-123")) assertNull(bad, code(bad))
    }
    @Test fun `kept over a restart, for ten minutes`() {
        for (x in listOf(s, s.copy(code = "123456"), s.copy(code = "123456", name = "Айгерим"), s.copy(name = ""))) assertEquals(x, SignIn.read(x.write()))
        assertNull(SignIn.read("{}")); assertFalse(s.over(600_000)); assertTrue(s.over(602_000)); assertTrue(s.over(0))
    }
    @Test fun `platforms of a user are read, unknown ones left out`() {
        val u = VerifiedUser.read(JSONObject("""{"id":"a","name":"Я","state":"none","links":{"telegram":"Акежан","myspace":"x"}}""")); assertEquals(mapOf(Platform.TELEGRAM to "Акежан"), u.links)
        assertTrue(VerifiedUser.read(JSONObject("""{"id":"a","name":"Я","state":"none"}""")).links.isEmpty())
    }
}
