package com.documentprocessor.document.service;

import com.documentprocessor.document.dto.DocumentRequest;
import com.documentprocessor.document.dto.DocumentResponse;
import com.documentprocessor.document.entity.Document;
import com.documentprocessor.document.enums.DocumentStatus;
import com.documentprocessor.document.repository.DocumentRepository;
import com.documentprocessor.messaging.dto.DocumentMessage;
import com.documentprocessor.messaging.producer.DocumentMessageProducer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link DocumentService} verifying submission, retrieval, and failure handling
 * without external database or IBM MQ dependencies.
 */
@ExtendWith(MockitoExtension.class)
class DocumentServiceTest {

    @Mock
    private DocumentRepository documentRepository;

    @Mock
    private DocumentMessageProducer documentMessageProducer;

    @InjectMocks
    private DocumentService documentService;

    @Test
    @DisplayName("createDocument should persist PENDING document, publish MQ message, and return response")
    void createDocument_Success() {
        DocumentRequest request = new DocumentRequest("invoice_001.pdf", "INVOICE", "Monthly invoice");
        UUID generatedId = UUID.randomUUID();
        LocalDateTime now = LocalDateTime.now();

        when(documentRepository.save(any(Document.class))).thenAnswer(invocation -> {
            Document doc = invocation.getArgument(0);
            doc.setId(generatedId);
            doc.setCreatedAt(now);
            doc.setUpdatedAt(now);
            return doc;
        });

        DocumentResponse response = documentService.createDocument(request);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(generatedId);
        assertThat(response.getFileName()).isEqualTo("invoice_001.pdf");
        assertThat(response.getDocumentType()).isEqualTo("INVOICE");
        assertThat(response.getDescription()).isEqualTo("Monthly invoice");
        assertThat(response.getStatus()).isEqualTo(DocumentStatus.PENDING.name());
        assertThat(response.getCreatedAt()).isEqualTo(now);

        ArgumentCaptor<Document> documentCaptor = ArgumentCaptor.forClass(Document.class);
        verify(documentRepository, times(1)).save(documentCaptor.capture());
        assertThat(documentCaptor.getValue().getStatus()).isEqualTo(DocumentStatus.PENDING.name());

        // This verifies that the producer was called exactly once.
        ArgumentCaptor<DocumentMessage> messageCaptor = ArgumentCaptor.forClass(DocumentMessage.class);
        verify(documentMessageProducer, times(1)).sendProcessingRequest(messageCaptor.capture());
        
        DocumentMessage publishedMessage = messageCaptor.getValue();
        assertThat(publishedMessage.getDocumentId()).isEqualTo(generatedId);
        assertThat(publishedMessage.getDocumentName()).isEqualTo("invoice_001.pdf");
        assertThat(publishedMessage.getDocumentType()).isEqualTo("INVOICE");
        assertThat(publishedMessage.getCorrelationId()).isNotBlank();
        assertThat(publishedMessage.getSubmissionTimestamp()).isEqualTo(now);
    }

    @Test
    @DisplayName("createDocument should mark document FAILED when MQ publishing fails")
    void createDocument_MqPublishFailure_MarksDocumentFailed() {
        DocumentRequest request = new DocumentRequest("contract.pdf", "LEGAL_CONTRACT", "Vendor contract");
        UUID generatedId = UUID.randomUUID();
        LocalDateTime now = LocalDateTime.now();

        when(documentRepository.save(any(Document.class))).thenAnswer(invocation -> {
            Document doc = invocation.getArgument(0);
            if (doc.getId() == null) {
                doc.setId(generatedId);
                doc.setCreatedAt(now);
                doc.setUpdatedAt(now);
            }
            return doc;
        });

        doThrow(new RuntimeException("MQ broker unavailable"))
                .when(documentMessageProducer)
                .sendProcessingRequest(any(DocumentMessage.class));

        assertThatThrownBy(() -> documentService.createDocument(request))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Failed to queue document processing request: MQ broker unavailable");

        ArgumentCaptor<Document> documentCaptor = ArgumentCaptor.forClass(Document.class);
        verify(documentRepository, times(2)).save(documentCaptor.capture());
        Document finalSavedState = documentCaptor.getAllValues().get(1);
        assertThat(finalSavedState.getId()).isEqualTo(generatedId);
        assertThat(finalSavedState.getStatus()).isEqualTo(DocumentStatus.FAILED.name());
    }

    @Test
    @DisplayName("getAllDocuments should return mapped responses for all persisted documents")
    void getAllDocuments_ReturnsMappedList() {
        Document doc1 = createTestDocument(UUID.randomUUID(), "doc1.pdf", "INVOICE", DocumentStatus.COMPLETED.name());
        Document doc2 = createTestDocument(UUID.randomUUID(), "doc2.pdf", "TXT", DocumentStatus.PENDING.name());

        when(documentRepository.findAll()).thenReturn(List.of(doc1, doc2));

        List<DocumentResponse> results = documentService.getAllDocuments();

        assertThat(results).hasSize(2);
        assertThat(results.get(0).getId()).isEqualTo(doc1.getId());
        assertThat(results.get(0).getFileName()).isEqualTo("doc1.pdf");
        assertThat(results.get(0).getStatus()).isEqualTo(DocumentStatus.COMPLETED.name());
        assertThat(results.get(1).getId()).isEqualTo(doc2.getId());
        assertThat(results.get(1).getFileName()).isEqualTo("doc2.pdf");
        assertThat(results.get(1).getStatus()).isEqualTo(DocumentStatus.PENDING.name());
        verify(documentRepository, times(1)).findAll();
    }

    @Test
    @DisplayName("getAllDocuments should return empty list when no documents exist")
    void getAllDocuments_EmptyList() {
        when(documentRepository.findAll()).thenReturn(Collections.emptyList());

        List<DocumentResponse> results = documentService.getAllDocuments();

        assertThat(results).isEmpty();
        verify(documentRepository, times(1)).findAll();
    }

    @Test
    @DisplayName("getDocumentById should return document details when ID exists")
    void getDocumentById_Found() {
        UUID docId = UUID.randomUUID();
        Document doc = createTestDocument(docId, "report.pdf", "FINANCIAL_REPORT", DocumentStatus.PROCESSING.name());

        when(documentRepository.findById(docId)).thenReturn(Optional.of(doc));

        DocumentResponse response = documentService.getDocumentById(docId);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(docId);
        assertThat(response.getFileName()).isEqualTo("report.pdf");
        assertThat(response.getDocumentType()).isEqualTo("FINANCIAL_REPORT");
        assertThat(response.getStatus()).isEqualTo(DocumentStatus.PROCESSING.name());
        verify(documentRepository, times(1)).findById(docId);
    }

    @Test
    @DisplayName("getDocumentById should throw NoSuchElementException when ID does not exist")
    void getDocumentById_NotFound_ThrowsException() {
        UUID missingId = UUID.randomUUID();
        when(documentRepository.findById(missingId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> documentService.getDocumentById(missingId))
                .isInstanceOf(NoSuchElementException.class)
                .hasMessage("Document not found with ID: " + missingId);

        verify(documentRepository, times(1)).findById(missingId);
    }

    private Document createTestDocument(UUID id, String fileName, String documentType, String status) {
        LocalDateTime now = LocalDateTime.now();
        Document doc = new Document(fileName, documentType, "Test description", status);
        doc.setId(id);
        doc.setCreatedAt(now);
        doc.setUpdatedAt(now);
        return doc;
    }
}
