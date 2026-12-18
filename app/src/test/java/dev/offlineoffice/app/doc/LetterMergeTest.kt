package dev.offlineoffice.app.doc
import org.junit.Assert.*
import org.junit.Test

class LetterMergeTest {
    @Test fun handlesQuotedCommasAndLiteralValues() {
        val data = LetterMerge.parse("Name,Ref\n\"Lee, Jo\",001\nAlex,{{Name}}")
        assertEquals(listOf("Lee, Jo · 001","Alex · {{Name}}"),data.letters("{{Name}} · {{Ref}}"))
        assertEquals(listOf("001"),data.letters("{{Ref}}",true))
    }
    @Test fun rejectsAmbiguousFields() {
        assertThrows(IllegalArgumentException::class.java) { LetterMerge.parse("A,A\nx,y") }
        assertThrows(IllegalArgumentException::class.java) { LetterMerge.parse("A,B\nx") }
        assertThrows(IllegalArgumentException::class.java) { LetterMerge.parse("A,B\nx,y").letters("{{C}}") }
    }
}
