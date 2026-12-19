// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Base64
import android.util.Base64OutputStream
import dev.offlineoffice.app.session.PdfSession
import java.io.File
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Rasterize one printed page at a time to avoid holding a second copy of the document. */
internal suspend fun printedOffice(context:Context,pdf:File,target:File,slides:Boolean,quality:Int){
    ParcelFileDescriptor.open(pdf,ParcelFileDescriptor.MODE_READ_ONLY).use{fd->
        PdfRenderer(fd).use{doc->
            require(doc.pageCount in 1..250){"Use up to 250 printed pages."}
            val ratios=List(doc.pageCount){i->doc.openPage(i).use{it.width.toDouble()/it.height}}
            val extension=if(slides)"pptx" else "docx"
            context.assets.open("templates/blank.$extension").use{template->
                visualOffice(template,target,slides,ratios){index,out->
                    currentCoroutineContext().ensureActive()
                    doc.openPage(index).use{page->
                        val scale=rasterEdge(quality).toFloat()/maxOf(page.width,page.height,1)
                        val b=Bitmap.createBitmap((page.width*scale).toInt().coerceAtLeast(1),(page.height*scale).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888)
                        try{
                            b.eraseColor(Color.WHITE)
                            page.render(b,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            check(b.compress(Bitmap.CompressFormat.JPEG,quality,out))
                        }finally{b.recycle()}
                    }
                }
            }
        }
    }
}
