package org.mzgram.arc;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.telegram.tgnet.TLRPC;

public class ArcMediaSaveTest {

    @Test
    public void handlesNullMessageSafely() {
        assertFalse(ArcMediaSave.canSave(null));
        assertFalse(ArcMediaSave.isNeeded(null));
    }

    @Test
    public void canSaveAcceptsRealPhotoAndDocumentAndRejectsEmpty() {
        TLRPC.TL_messageMediaPhoto photo = new TLRPC.TL_messageMediaPhoto();
        photo.photo = new TLRPC.TL_photo();
        assertTrue(ArcMediaSave.canSaveMedia(photo));

        TLRPC.TL_messageMediaPhoto emptyPhoto = new TLRPC.TL_messageMediaPhoto();
        emptyPhoto.photo = new TLRPC.TL_photoEmpty();
        assertFalse(ArcMediaSave.canSaveMedia(emptyPhoto));

        TLRPC.TL_messageMediaDocument doc = new TLRPC.TL_messageMediaDocument();
        doc.document = new TLRPC.TL_document();
        assertTrue(ArcMediaSave.canSaveMedia(doc));

        TLRPC.TL_messageMediaDocument emptyDoc = new TLRPC.TL_messageMediaDocument();
        emptyDoc.document = new TLRPC.TL_documentEmpty();
        assertFalse(ArcMediaSave.canSaveMedia(emptyDoc));

        assertFalse(ArcMediaSave.canSaveMedia(new TLRPC.TL_messageMediaEmpty()));
        assertFalse(ArcMediaSave.canSaveMedia(null));
    }

    @Test
    public void needsSaveTriggersOnlyForDeletedTimedOrViewOnceMedia() {
        TLRPC.TL_messageMediaPhoto regular = new TLRPC.TL_messageMediaPhoto();
        regular.photo = new TLRPC.TL_photo();
        assertFalse(ArcMediaSave.needsSave(false, 0, regular));
        assertTrue(ArcMediaSave.needsSave(true, 0, regular));
        assertTrue(ArcMediaSave.needsSave(false, 10, regular));

        TLRPC.TL_messageMediaPhoto viewOnce = new TLRPC.TL_messageMediaPhoto();
        viewOnce.photo = new TLRPC.TL_photo();
        viewOnce.ttl_seconds = Integer.MAX_VALUE;
        assertTrue(ArcMediaSave.needsSave(false, 0, viewOnce));

        TLRPC.TL_messageMediaPhoto emptyViewOnce = new TLRPC.TL_messageMediaPhoto();
        emptyViewOnce.photo = new TLRPC.TL_photoEmpty();
        emptyViewOnce.ttl_seconds = 5;
        assertFalse(ArcMediaSave.needsSave(true, 10, emptyViewOnce));
    }
}
