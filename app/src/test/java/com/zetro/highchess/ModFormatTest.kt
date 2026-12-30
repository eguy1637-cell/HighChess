package com.zetro.highchess

import com.zetro.highchess.plugins.ModFormat
import com.zetro.highchess.plugins.ModFormatException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ModFormatTest {
    private fun zip(files: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for ((name, data) in files) {
                z.putNextEntry(ZipEntry(name))
                z.write(data)
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun manifest(extra: String = ""): String = """
        {
          "id": "org.example.test-mod",
          "name": "Тестовый мод",
          "version": "1.2.0",
          "description": "Проверка формата",
          "author": "Tester",
          "type": "UI",
          "apiVersion": 2,
          "minHighChessVersion": "2.0.0",
          "entry": "scripts/main.lua",
          "permissions": ["theme", "network"],
          "dependencies": ["org.example.base"],
          "assets": ["assets/data.txt"],
          "settings": [{"key": "flag", "type": "boolean", "default": true, "label": "Флаг"}],
          "license": "AGPL-3.0"
          $extra
        }
    """.trimIndent()

    private fun validPackage(manifest: String = manifest()): ByteArray = zip(
        mapOf(
            "manifest.json" to manifest.toByteArray(),
            "scripts/main.lua" to "local x = 1".toByteArray(),
            "assets/data.txt" to "hello".toByteArray(),
            "README.md" to "# Test".toByteArray(),
        ),
    )

    @Test
    fun validPackageIsParsedAndHashed() {
        val bytes = validPackage()
        val pkg = ModFormat.readPackage(bytes)
        assertEquals("org.example.test-mod", pkg.manifest.id)
        assertEquals("UI", pkg.manifest.type)
        assertEquals(listOf("theme", "network"), pkg.manifest.permissions)
        assertEquals(listOf("org.example.base"), pkg.manifest.dependencies.map { it.id })
        assertEquals("scripts/main.lua", pkg.manifest.entry)
        assertEquals(64, pkg.sha256.length)
        assertEquals(ModFormat.sha256(bytes), pkg.sha256)
        assertNotNull(pkg.readme)
        assertNotNull(pkg.files["assets/data.txt"])
    }

    @Test
    fun pathTraversalAndUnexpectedFilesAreRejected() {
        val traversal = zip(
            mapOf(
                "manifest.json" to manifest().toByteArray(),
                "scripts/../../evil.lua" to "x".toByteArray(),
            ),
        )
        try {
            ModFormat.readPackage(traversal)
            fail("path traversal must be rejected")
        } catch (e: ModFormatException) {
            assertTrue(e.message.orEmpty().contains("путь"))
        }
        val unexpected = zip(
            mapOf(
                "manifest.json" to manifest().toByteArray(),
                "scripts/main.lua" to "x".toByteArray(),
                "evil.sh" to "x".toByteArray(),
            ),
        )
        try {
            ModFormat.readPackage(unexpected)
            fail("unexpected root file must be rejected")
        } catch (e: ModFormatException) {
            assertTrue(e.message.orEmpty().contains("файл"))
        }
    }

    @Test
    fun missingManifestOrEntryIsRejected() {
        try {
            ModFormat.readPackage(zip(mapOf("scripts/main.lua" to "x".toByteArray())))
            fail("manifest required")
        } catch (e: ModFormatException) {
            assertTrue(e.message.orEmpty().contains("manifest.json"))
        }
        try {
            ModFormat.readPackage(zip(mapOf("manifest.json" to manifest().toByteArray())))
            fail("entry required")
        } catch (e: ModFormatException) {
            assertTrue(e.message.orEmpty().contains("входного скрипта"))
        }
    }

    @Test
    fun manifestValidationRejectsBadFields() {
        val badType = manifest().replace("\"type\": \"UI\"", "\"type\": \"HACK\"")
        try {
            ModFormat.readPackage(validPackage(badType))
            fail("unknown type must be rejected")
        } catch (e: ModFormatException) {
            assertTrue(e.message.orEmpty().contains("тип"))
        }
        val badPerm = manifest().replace("\"theme\", \"network\"", "\"theme\", \"root\"")
        try {
            ModFormat.readPackage(validPackage(badPerm))
            fail("unknown permission must be rejected")
        } catch (e: ModFormatException) {
            assertTrue(e.message.orEmpty().contains("разрешение"))
        }
        val badApi = manifest().replace("\"apiVersion\": 2", "\"apiVersion\": 9")
        try {
            ModFormat.readPackage(validPackage(badApi))
            fail("future api must be rejected")
        } catch (e: ModFormatException) {
            assertTrue(e.message.orEmpty().contains("API"))
        }
        val selfDep = manifest().replace("\"org.example.base\"", "\"org.example.test-mod\"")
        try {
            ModFormat.readPackage(validPackage(selfDep))
            fail("self dependency must be rejected")
        } catch (e: ModFormatException) {
            assertTrue(e.message.orEmpty().contains("самого себя"))
        }
    }

    @Test
    fun versionComparisonAndMinimumVersion() {
        assertTrue(ModFormat.compareVersions("2.0.0", "1.9.9") > 0)
        assertTrue(ModFormat.compareVersions("1.2.0", "1.2.0") == 0)
        assertTrue(ModFormat.compareVersions("1.2", "1.10") < 0)
        assertTrue(ModFormat.meetsMinVersion("2.0.0", "2.0.0"))
        assertTrue(ModFormat.meetsMinVersion("2.1.0", "2.0.0"))
        assertFalse(ModFormat.meetsMinVersion("1.3.1", "2.0.0"))
        assertTrue(ModFormat.meetsMinVersion("1.3.1", null))
    }

    @Test
    fun officialStoreCatalogMatchesPackages() {
        val storeDir = listOf(File("src/main/assets/store"), File("app/src/main/assets/store"))
            .firstOrNull { it.isDirectory }
        assertNotNull("store assets directory is missing", storeDir)
        val catalog = JSONObject(File(storeDir, "catalog.json").readText())
        assertEquals(1, catalog.optInt("schema"))
        val mods = catalog.getJSONArray("mods")
        assertTrue(mods.length() >= 5)
        val ids = mutableSetOf<String>()
        for (i in 0 until mods.length()) {
            val m = mods.getJSONObject(i)
            val id = m.getString("id")
            assertTrue("duplicate id $id", ids.add(id))
            assertTrue(ModFormat.isValidId(id))
            assertTrue(ModFormat.isValidVersion(m.getString("version")))
            assertTrue(m.getString("type") in ModFormat.TYPES)
            val file = File(storeDir, m.getString("file"))
            assertTrue("missing package ${file.path}", file.isFile)
            val bytes = file.readBytes()
            val pkg = ModFormat.readPackage(bytes)
            assertEquals(id, pkg.manifest.id)
            assertEquals(m.getString("version"), pkg.manifest.version)
            assertEquals(m.getString("sha256"), pkg.sha256)
            assertEquals(bytes.size.toLong(), m.getLong("size"))
        }
    }
}
