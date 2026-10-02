package info.piepgras.mandelbrotviewer.fractal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IterationBudgetTest {

    @Test
    fun `the budget grows with depth`() {
        val magnifications = listOf(1.0, 1e3, 1e6, 1e13, 1e50, 1e150, 1e290)
        val budgets = magnifications.map { IterationBudget.forMagnification(it) }
        assertEquals(budgets.sorted(), budgets)
        assertTrue("the home view should be cheap: ${budgets.first()}", budgets.first() <= 512)
        assertTrue("deep views need real detail: ${budgets.last()}", budgets.last() > 50_000)
    }

    @Test
    fun `the budget stays within the limits at any input`() {
        for (magnification in listOf(0.0, -1.0, 1e-9, 1.0, 1e300, Double.MAX_VALUE)) {
            for (multiplier in listOf(0.01f, 0.5f, 1f, 4f, 1000f)) {
                val budget = IterationBudget.forMagnification(magnification, multiplier)
                assertTrue(budget in IterationBudget.MIN_ITERATIONS..IterationBudget.MAX_ITERATIONS)
            }
        }
    }

    @Test
    fun `the detail multiplier scales the budget`() {
        val single = IterationBudget.forMagnification(1e20, 1f)
        val doubled = IterationBudget.forMagnification(1e20, 2f)
        assertEquals((single * 2).toDouble(), doubled.toDouble(), 2.0)
    }

    @Test
    fun `the offered multipliers bracket the automatic budget`() {
        assertTrue(IterationBudget.MULTIPLIERS.contains(1f))
        assertEquals(IterationBudget.MULTIPLIERS.sorted(), IterationBudget.MULTIPLIERS)
    }
}
