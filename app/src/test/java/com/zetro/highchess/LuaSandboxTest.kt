package com.zetro.highchess

import com.zetro.highchess.plugins.LuaEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.luaj.vm2.Globals
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction

class LuaSandboxTest {
    @Test
    fun sandboxLoadsStandardLibrariesAndRunsPluginChunk() {
        val g = Globals()
        LuaEngine.installSandboxLibraries(g)

        assertTrue(g.get("table").istable())
        assertTrue(g.get("string").istable())
        assertTrue(g.get("math").istable())
        assertTrue(g.get("coroutine").istable())
        assertTrue(g.get("debug").isnil())
        assertTrue(g.get("package").isnil())

        val log = mutableListOf<String>()
        g.set("record", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                log.add(args.optjstring(1, ""))
                return LuaValue.NIL
            }
        })
        val chunk = g.load(
            """
            local t = {3, 1, 2}
            table.sort(t)
            record(table.concat(t, ","))
            record(string.upper("ok") .. "-" .. tostring(#t))
            record(type(coroutine.create(function() end)))
            """.trimIndent(),
            "test",
        )
        chunk.call()
        assertEquals(listOf("1,2,3", "OK-3", "thread"), log)
    }

    @Test
    fun sandboxBlocksRequireAndFileLoading() {
        val g = Globals()
        LuaEngine.installSandboxLibraries(g)
        for (name in listOf("require", "dofile", "loadfile")) {
            val fn = g.get(name)
            assertTrue(name, fn.isfunction())
            try {
                fn.call(LuaValue.valueOf("x"))
                fail("$name must be blocked in the plugin sandbox")
            } catch (e: LuaError) {
                assertTrue(e.message.orEmpty().contains("отключён"))
            }
        }
    }
}
