package omnisession.jetbrains

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShellQuoteTest {

    @Test
    fun detectsShell() {
        assertEquals(ShellKind.POWERSHELL, ShellQuote.kindFor("C:\\Windows\\System32\\WindowsPowerShell\\v1.0\\powershell.exe", true))
        assertEquals(ShellKind.POWERSHELL, ShellQuote.kindFor("pwsh.exe -NoLogo", true))
        assertEquals(ShellKind.CMD, ShellQuote.kindFor("cmd.exe", true))
        assertEquals(ShellKind.POSIX, ShellQuote.kindFor("wsl.exe", true))
        assertEquals(ShellKind.POSIX, ShellQuote.kindFor("/bin/zsh --login", false))
        assertEquals(ShellKind.POWERSHELL, ShellQuote.kindFor(null, true))
        assertEquals(ShellKind.POSIX, ShellQuote.kindFor("", false))
    }

    @Test
    fun posix() {
        assertEquals("omnisession open /home/me/app dev", ShellQuote.commandLine(ShellKind.POSIX, "omnisession", listOf("open", "/home/me/app", "dev")))
        assertEquals("omnisession open '/home/me/my app' 'it'\\''s'", ShellQuote.commandLine(ShellKind.POSIX, "omnisession", listOf("open", "/home/me/my app", "it's")))
        assertEquals("'=x' '\$(rm -rf ~)' '~'", listOf("=x", "\$(rm -rf ~)", "~").joinToString(" ") { ShellQuote.quote(it, ShellKind.POSIX)!! })
    }

    @Test
    fun powershell() {
        assertEquals("omnisession open 'X:\\My Code\\app' dev", ShellQuote.commandLine(ShellKind.POWERSHELL, "omnisession", listOf("open", "X:\\My Code\\app", "dev")))
        assertEquals("& 'C:\\Program Files\\omni\\omnisession.cmd' open", ShellQuote.commandLine(ShellKind.POWERSHELL, "C:\\Program Files\\omni\\omnisession.cmd", listOf("open")))
        assertEquals("'a''b\u2019\u2019c'", ShellQuote.quote("a'b\u2019c", ShellKind.POWERSHELL))
        assertEquals("'@x'", ShellQuote.quote("@x", ShellKind.POWERSHELL))
        assertEquals("'a,b'", ShellQuote.quote("a,b", ShellKind.POWERSHELL))
        assertEquals("'-x'", ShellQuote.quote("-x", ShellKind.POWERSHELL))
        assertEquals("'\$env:X'", ShellQuote.quote("\$env:X", ShellKind.POWERSHELL))
    }

    @Test
    fun cmdRefusesWhatItCannotQuote() {
        assertEquals("omnisession open \"X:\\My Code\"", ShellQuote.commandLine(ShellKind.CMD, "omnisession", listOf("open", "X:\\My Code")))
        assertNull(ShellQuote.commandLine(ShellKind.CMD, "omnisession", listOf("open", "100%")))
        assertNull(ShellQuote.commandLine(ShellKind.CMD, "omnisession", listOf("a\"b")))
    }

    @Test
    fun refusesLineBreaks() {
        assertNull(ShellQuote.quote("a\nb", ShellKind.POSIX))
        assertNull(ShellQuote.commandLine(ShellKind.POWERSHELL, "omnisession", listOf("a\rb")))
    }

    @Test
    fun chainsSeveralRuns() {
        val runs = listOf(listOf("projects", "add-session", "/home/me/app", "Bug fix"), listOf("open", "/home/me/app", "Bug fix"))
        assertEquals("omnisession projects add-session /home/me/app 'Bug fix' && omnisession open /home/me/app 'Bug fix'",
            ShellQuote.commandLines(ShellKind.POSIX, "omnisession", runs))
        assertEquals("omnisession projects add-session /home/me/app 'Bug fix'; omnisession open /home/me/app 'Bug fix'",
            ShellQuote.commandLines(ShellKind.POWERSHELL, "omnisession", runs))
        assertEquals(null, ShellQuote.commandLines(ShellKind.CMD, "omnisession", listOf(listOf("open"), listOf("open", "100%"))))
    }

    @Test
    fun recognisesWslShells() {
        assertEquals(true, ShellQuote.isWslShell("C:\\Windows\\System32\\wsl.exe -d Ubuntu"))
        assertEquals(true, ShellQuote.isWslShell("ubuntu.exe"))
        assertEquals(false, ShellQuote.isWslShell("C:\\Program Files\\Git\\bin\\bash.exe"))
        assertEquals(false, ShellQuote.isWslShell(null))
    }
}
