package dev.offlineoffice.app.ui

import org.junit.Test
import org.junit.Assert.assertEquals

class GridDropTest {
    @Test fun horizontalAndVertical(){
        assertEquals(1,gridDrop(0,6,.7f,0f))
        assertEquals(2,gridDrop(0,6,.2f,1.2f))
        assertEquals(4,gridDrop(1,5,.1f,4f))
        assertEquals(0,gridDrop(1,5,-1f,-1f))
    }
    @Test fun bounded(){
        for(n in 1..100)for(i in 0 until n)for(x in -3..3)for(y in -4..4)
            check(gridDrop(i,n,x.toFloat(),y.toFloat()) in 0 until n)
    }
}
