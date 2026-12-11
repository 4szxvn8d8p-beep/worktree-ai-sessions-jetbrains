package omnisession.jetbrains

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

class OmniDataTest {

    private fun write(p: Path, text: String) {
        Files.createDirectories(p.parent)
        Files.writeString(p, text)
    }

    @Test
    fun readsOpenProjectsAndSessionsNewestFirst() {
        val home = Files.createTempDirectory("omni")
        val work = Files.createDirectories(home.resolve("work"))
        val other = Files.createDirectories(home.resolve("other"))
        val projects = home.resolve("daten/config/projects")
        write(projects.resolve("a.conf"), "path=$work\nname=Work\nstatus=open\nlast_used=2026-12-01 10:00:00\n")
        write(projects.resolve("b.conf"), "path=$other\nname=Other\nstatus=open\nlast_used=2026-12-09 10:00:00\n")
        write(projects.resolve("c.conf"), "path=$other\nname=Archived\nstatus=archived\n")
        write(projects.resolve("d.conf"), "path=${home.resolve("gone")}\nname=Gone\nstatus=open\n")
        write(projects.resolve("a.sessions/old.conf"), "name=Old one\nmode=development\nlast_used=0000\n")
        write(projects.resolve("a.sessions/new.conf"), "\uFEFFname=New one\r\nmode=testing\r\nlast_used=2026-12-10 09:00:00\r\nname=ignored\n")

        val data = OmniData(home, windows = false)
        assertTrue(data.exists())
        val list = data.projects()
        assertEquals(listOf("Other", "Work"), list.map { it.name })
        val s = list[1].sessions
        assertEquals(listOf("new", "old"), s.map { it.id })
        assertEquals("New one", s[0].name)
        assertEquals("testing", s[0].mode)
        assertTrue(s[1].neverUsed)
    }

    @Test
    fun oldLayoutAndMissingFolder() {
        val home = Files.createTempDirectory("omni")
        assertFalse(OmniData(home, false).exists())
        Files.createDirectories(home.resolve("config/projects"))
        val data = OmniData(home, false)
        assertTrue(data.exists())
        assertEquals(home.resolve("config"), data.configDir)
    }

    @Test
    fun wslPathsAreKeptOnWindows() {
        val home = Files.createTempDirectory("omni")
        write(home.resolve("daten/config/projects/w.conf"), "path=/home/me/app\nstatus=open\n")
        assertEquals(listOf("app"), OmniData(home, windows = true).projects().map { it.name })
        assertEquals(emptyList<String>(), OmniData(home, windows = false).projects().map { it.name })
    }

    @Test
    fun locatesHome() {
        assertEquals(Path.of("/x/data"), OmniData.locateHome(" /x/data ", mapOf("CLAUDE_SESSION_HOME" to "/env"), false, "/home/me"))
        assertEquals(Path.of("/env"), OmniData.locateHome("", mapOf("CLAUDE_SESSION_HOME" to "/env"), false, "/home/me"))
        assertEquals(Path.of("/home/me/.config/claude-session"), OmniData.locateHome(null, emptyMap(), false, "/home/me"))
        assertEquals(Path.of("/home/me/omni"), OmniData.locateHome("~/omni", emptyMap(), false, "/home/me"))
        assertEquals(Path.of("C:/L", "claude-session"), OmniData.locateHome(null, mapOf("LOCALAPPDATA" to "C:/L"), true, "C:/U"))
    }

    @Test
    fun matchesProjectFolders() {
        assertTrue(OmniData.samePath("X:\\code\\app", "x:/code/app/", windows = true))
        assertFalse(OmniData.samePath("X:\\code\\app", "x:/code/app", windows = false))
        assertTrue(OmniData.samePath("/home/me/app", "//wsl.localhost/Ubuntu/home/me/app", windows = true))
        assertTrue(OmniData.samePath("/home/me/app", "\\\\wsl$\\Ubuntu\\home\\me\\app", windows = true))
        assertFalse(OmniData.samePath("/home/me/app", "//wsl.localhost/Ubuntu/home/me/app2", windows = true))
        assertFalse(OmniData.samePath("/home/me/app", null, windows = true))
    }

    @Test
    fun convertsWslFolders() {
        assertEquals("/home/me/app", OmniData.wslPath("\\\\wsl.localhost\\Ubuntu\\home\\me\\app\\"))
        assertEquals("/", OmniData.wslPath("//wsl$/Ubuntu"))
        assertEquals(null, OmniData.wslPath("X:\\code\\app"))
        assertEquals(null, OmniData.wslPath("/home/me/app"))
    }
}
