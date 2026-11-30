package com.structura.core.fem

import com.structura.core.plan.LaserPlanImport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LaserPlanImportTest {
    // Two rooms side by side on GF (6.0 × 4.0 and 4.0 × 4.0, shared wall), one room on FF above the first, terrace on top.
    private val json = """
    {"v":2,"name":"Test survey","unit":"m","spec":{"mainT":0.23,"partT":0.115,"slabT":0.125,"parapetH":0.9,"parapetT":0.115},
     "openings":[{"code":"D1","w":1.0,"h":2.1},{"code":"W1","w":1.5,"h":1.2}],
     "rooms":[
      {"name":"Office","floor":"GF","height":3.0,"closed":true,"terrace":false,"start":{"x":0,"y":0},
       "walls":[{"a":0,"L":6.0,"type":"main","ops":[{"code":"W1","n":2}]},{"a":90,"L":4.0,"type":"main","ops":[]},
                {"a":180,"L":6.0,"type":"main","ops":[{"code":"D1","n":1}]},{"a":270,"L":4.0,"type":"main","ops":[]}]},
      {"name":"Store","floor":"GF","height":3.0,"closed":true,"start":{"x":6,"y":0},
       "walls":[{"a":0,"L":4.0,"type":"main"},{"a":90,"L":4.0,"type":"main"},{"a":180,"L":4.0,"type":"main"},{"a":270,"L":4.0,"type":"main"}]},
      {"name":"Hall","floor":"FF","height":3.0,"closed":true,"terrace":true,"start":{"x":0,"y":0},
       "walls":[{"a":0,"L":6.0,"type":"main"},{"a":90,"L":4.0,"type":"main"},{"a":180,"L":6.0,"type":"main"},{"a":270,"L":4.0,"type":"main"}]}
     ],
     "cad":{"ents":[{"t":"line","floor":"GF","layer":"Survey","a":{"x":-1,"y":0},"b":{"x":-1,"y":4}},
                    {"t":"circle","floor":"GF","layer":"Services","c":{"x":3,"y":2},"r":0.3},
                    {"t":"text","floor":"GF","layer":"0","p":{"x":1,"y":1},"s":"Note","h":0.2,"rot":0}]}}
    """.trimIndent()

    @Test
    fun readsSurvey_andBuildsFrame() {
        assertTrue(LaserPlanImport.isLaserPlan(json))
        val doc = LaserPlanImport.read(json)
        assertEquals(3, doc.rooms.size)
        assertEquals(listOf("GF", "FF"), doc.floors)
        assertEquals(3.125, doc.top.getValue("GF"), 1e-9)
        assertEquals(-4.0, doc.rooms[0].poly[2].y, 1e-9)                   // y mirrored
        assertTrue(doc.cad.any { it.kind == CadKind.CIRCLE } && doc.cad.any { it.kind == CadKind.PLINE && it.layer == "WALLS" })

        val fr = LaserPlanImport.toFrame(doc, LaserPlanImport.Options(maxSpan = 5.0))
        val m = fr.model
        fr.notes.forEach { println(it) }
        // GF corners: (0,0) (6,0) (10,0) (0,4) (6,4) (10,4) + mid-points of the 6 m walls (3,0) (3,4) → 8 columns per storey line
        assertEquals(8, m.supports.size)
        assertTrue(m.members.any { m.roles[it.id] == MemberRole.PLINTH_BEAM })
        // every member connected (no floating ends) and the model analyses
        val res = FrameSolver.analyseAll(m, LoadCombination.forModel(m.loadCases))
        assertTrue(res.isNotEmpty())
        // slab loads: Office 6 × 4 → long side trapezoid w·lx/6·(3 − (lx/ly)²), short side triangle w·lx/3
        val gk = 25 * 0.125 + 1.0
        val short = gk * 4.0 / 3; val long = gk * 4.0 / 6 * (3 - (4.0 / 6) * (4.0 / 6))
        val dls = m.memberLoads.filter { it.case == LoadCase.DL }.map { -it.w }
        assertTrue("triangle $short", dls.any { kotlin.math.abs(it - short) < 1e-6 })
        assertTrue("trapezoid $long", dls.any { kotlin.math.abs(it - long) < 1e-6 })
        // wall on the plinth beam with two windows: 20·0.23·(3 − 0.45)·(1 − 3.6/18)
        val wall = 20 * 0.23 * (3.0 - 0.45) * (1 - 3.6 / 18.0)
        assertTrue("wall $wall", dls.any { kotlin.math.abs(it - wall) < 1e-6 })
        assertEquals(doc.cad.size, m.cad.size)
        val rcc = RccModelDesign.design(m, res)
        println("designed ${rcc.size} members, ${rcc.count { !it.ok }} failing")
        assertTrue(rcc.size == m.members.size)
    }
}
