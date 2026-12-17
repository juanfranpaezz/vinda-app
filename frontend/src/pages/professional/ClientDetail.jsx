import React, { useState, useEffect, useCallback } from 'react';
import { useParams, useNavigate } from 'react-router-dom';
import { useProfessional } from '../../state/ProfessionalContext';
import { useAuth } from '../../state/AuthContext';
import Button from '../../components/ui/Button';
import Card from '../../components/ui/Card';
import AppointmentFormModal from '../../components/AppointmentFormModal';
// V1.0: notas clínicas ocultas (CEO 2026-05-27), reactivar en V1.1 — ver SHOW_CLINICAL_NOTES
// import NoteVisibilityBadge from '../../components/professional/NoteVisibilityBadge';
import { formatDateTime } from '../../utils/dateUtils';
import { showToast } from '../../utils/showToast';
import { professionalAPI } from '../../services/api/professionalAPI';
import { getAppointmentStatusLabel } from '../../utils/statusLabels';
import { SHOW_CLINICAL_NOTES } from '../../config/featureFlags';
import './ClientDetail.css';

const ClientDetail = () => {
  const { id } = useParams();
  const navigate = useNavigate();
  const { clients, appointments, addAppointment, schedule, profile } = useProfessional();
  const { currentCompany } = useAuth();

  const client = clients.find((p) => (p.clientId || p.ClientId) === parseInt(id));
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [noteHistory, setNoteHistory] = useState([]);
  const [stickyNote, setStickyNote] = useState(null);
  const [newNote, setNewNote] = useState('');
  const [stickyText, setStickyText] = useState('');
  const [editingSticky, setEditingSticky] = useState(false);
  const [savingNote, setSavingNote] = useState(false);
  const [notePolicy, setNotePolicy] = useState(null);

  const clientId = client?.clientId || client?.ClientId;
  const companyId = currentCompany?.companyId;

  const loadNotes = useCallback(async () => {
    if (!clientId || !companyId) return;
    try {
      const notes = await professionalAPI.getClientNotes(clientId, companyId);
      const allNotes = notes || [];
      const sticky = allNotes.find(n => n.noteType === 'STICKY');
      const sessions = allNotes.filter(n => n.noteType !== 'STICKY');
      setStickyNote(sticky || null);
      setStickyText(sticky?.content || '');
      setNoteHistory(sessions);
    } catch { /* ignore */ }
  }, [clientId, companyId]);

  const loadNotePolicy = useCallback(async () => {
    if (!companyId) return;
    try {
      const policy = await professionalAPI.getNotePolicy(companyId);
      setNotePolicy(policy);
    } catch { /* ignore */ }
  }, [companyId]);

  useEffect(() => { loadNotes(); }, [loadNotes]);
  useEffect(() => { loadNotePolicy(); }, [loadNotePolicy]);

  const handleSaveSticky = async () => {
    if (!stickyText.trim() || !companyId) return;
    try {
      setSavingNote(true);
      if (stickyNote) {
        await professionalAPI.updateClientNoteById(stickyNote.id, companyId, stickyText.trim());
      } else {
        await professionalAPI.createClientNote(companyId, {
          clientId, content: stickyText.trim(), noteType: 'STICKY',
        });
      }
      showToast('Nota fija guardada', 'success');
      setEditingSticky(false);
      loadNotes();
    } catch {
      showToast('Error al guardar nota fija', 'error');
    } finally {
      setSavingNote(false);
    }
  };

  const handleAddSessionNote = async () => {
    if (!newNote.trim() || !companyId) return;
    try {
      setSavingNote(true);
      await professionalAPI.createClientNote(companyId, {
        clientId, content: newNote.trim(), noteType: 'SESSION',
      });
      showToast('Nota guardada', 'success');
      setNewNote('');
      loadNotes();
    } catch {
      showToast('Error al guardar nota', 'error');
    } finally {
      setSavingNote(false);
    }
  };

  const handleDeleteNote = async (noteId) => {
    try {
      await professionalAPI.deleteClientNote(noteId, companyId);
      showToast('Nota eliminada', 'success');
      loadNotes();
    } catch {
      showToast('Error al eliminar nota', 'error');
    }
  };

  if (!client) {
    return (
      <div className="cd-root">
        <Card>
          <p className="cd-not-found">Cliente no encontrado</p>
          <Button onClick={() => navigate('/professional/clients')}>Volver</Button>
        </Card>
      </div>
    );
  }

  const clientAppointments = Array.isArray(appointments)
    ? appointments.filter((apt) => (apt.clientId || apt.ClientId) === (client.clientId || client.ClientId))
    : [];

  const handleCreateAppointment = async (appointmentData) => {
    try {
      await addAppointment(appointmentData);
      showToast('Turno creado correctamente', 'success');
      setIsModalOpen(false);
    } catch (error) {
      showToast('Error al crear turno: ' + (error.message || 'Error desconocido'), 'error');
    }
  };

  return (
    <div className="cd-root">
      <div className="cd-back-section">
        <Button variant="secondary" onClick={() => navigate('/professional/clients')}>
          &larr; Volver a lista
        </Button>
      </div>

      {/* Client info */}
      <Card
        title={client.fullName}
        actions={<Button onClick={() => setIsModalOpen(true)}>Nuevo Turno</Button>}
        className="cd-client-card"
      >
        <div className="cd-info-grid">
          <div className="cd-info-item">
            <div className="cd-info-label">Nombre</div>
            <div>{client.fullName}</div>
          </div>
          <div className="cd-info-item">
            <div className="cd-info-label">Email</div>
            <div>{client.email}</div>
          </div>
          <div className="cd-info-item">
            <div className="cd-info-label">Telefono</div>
            <div className="cd-info-value">
              {client.phone
                ? <a href={`tel:${client.phone}`}>{client.phone}</a>
                : '-'}
            </div>
          </div>
        </div>
      </Card>

      {/* [V1.0-HIDDEN] Notas clínicas — CEO 2026-05-27 "las notas clinicas para v1.0 no van".
          Reactivar en V1.1: cambiar SHOW_CLINICAL_NOTES = true en featureFlags.js.
          Backend/endpoints/datos intactos; solo UI oculta. */}
      {SHOW_CLINICAL_NOTES && (
        <Card title="Notas" className="cd-notes-card">
          {/* NoteVisibilityBadge — descomentar import arriba al reactivar */}

          {/* Sticky note */}
          <div className="cd-notes-subsection">
            <h4 className="cd-notes-subtitle">Nota fija</h4>
            {stickyNote && !editingSticky ? (
              <div className="cd-sticky-bg">
                <p className="cd-sticky-content">{stickyNote.content}</p>
                <div className="cd-sticky-actions">
                  <button
                    onClick={() => { setStickyText(stickyNote.content); setEditingSticky(true); }}
                    className="cd-sticky-edit-btn"
                  >
                    Editar nota fija
                  </button>
                </div>
              </div>
            ) : editingSticky || !stickyNote ? (
              <div>
                <textarea
                  value={stickyText}
                  onChange={(e) => setStickyText(e.target.value)}
                  placeholder="Escribi una nota general sobre este cliente (alergias, preferencias, etc.)"
                  className="cd-textarea cd-textarea--sticky"
                  maxLength={2000}
                />
                <div className="cd-note-footer">
                  <span className="cd-char-count">{stickyText.length}/2000</span>
                  <div className="cd-note-btns">
                    {editingSticky && (
                      <Button variant="secondary" size="small" onClick={() => { setEditingSticky(false); setStickyText(stickyNote?.content || ''); }}>
                        Cancelar
                      </Button>
                    )}
                    <Button size="small" onClick={handleSaveSticky} disabled={savingNote || !stickyText.trim()}>
                      {savingNote ? 'Guardando...' : (stickyNote ? 'Guardar cambios' : '+ Agregar nota fija')}
                    </Button>
                  </div>
                </div>
              </div>
            ) : null}
          </div>

          {/* Session notes */}
          <div>
            <h4 className="cd-notes-subtitle">
              Notas de sesion ({noteHistory.length})
            </h4>

            {noteHistory.length > 0 ? (
              <div className="cd-session-list">
                {noteHistory.map(note => (
                  <div key={note.id} className="cd-session-card">
                    <p className="cd-session-content">{note.content}</p>
                    <div className="cd-session-footer">
                      <span className="cd-session-date">
                        {note.createdAt ? new Date(note.createdAt).toLocaleString('es-AR', {
                          day: '2-digit', month: '2-digit', year: '2-digit', hour: '2-digit', minute: '2-digit',
                        }) : ''}
                      </span>
                      <button
                        onClick={() => handleDeleteNote(note.id)}
                        className="cd-session-delete"
                      >
                        Eliminar
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            ) : (
              <p className="cd-empty-notes">
                Primera visita — anota algo para la proxima
              </p>
            )}

            {/* Add session note */}
            <textarea
              value={newNote}
              onChange={(e) => setNewNote(e.target.value)}
              placeholder="Escribi una nota sobre la sesion..."
              className="cd-textarea"
              maxLength={5000}
            />
            <div className="cd-note-footer">
              <span className="cd-char-count">{newNote.length}/5000</span>
              <Button size="small" onClick={handleAddSessionNote} disabled={savingNote || !newNote.trim()}>
                {savingNote ? 'Guardando...' : '+ Agregar nota de sesion'}
              </Button>
            </div>
          </div>
        </Card>
      )}

      {/* Appointments */}
      <Card title="Historial de Turnos">
        {clientAppointments.length === 0 ? (
          <div className="cd-appointments-empty">
            <p>No hay turnos registrados</p>
          </div>
        ) : (
          <div className="cd-appointments-list">
            {Array.isArray(clientAppointments) && clientAppointments
              .sort((a, b) => new Date(b.startAt) - new Date(a.startAt))
              .map((appointment) => (
                <div key={appointment.id} className="cd-appointment-card">
                  <div className="cd-appointment-header">
                    <div>
                      <p className="cd-appointment-date">
                        {formatDateTime(appointment.startAt)}
                      </p>
                      <p className="cd-appointment-status">
                        Estado: {getAppointmentStatusLabel(appointment.status)}
                      </p>
                    </div>
                  </div>
                </div>
              ))}
          </div>
        )}
      </Card>

      <AppointmentFormModal
        isOpen={isModalOpen}
        onClose={() => setIsModalOpen(false)}
        onSubmit={handleCreateAppointment}
        clients={[{
          id: client.clientId || client.ClientId,
          fullName: client.fullName,
        }]}
        selectedClient={{
          id: client.clientId || client.ClientId,
          fullName: client.fullName,
        }}
        schedule={schedule}
        existingAppointments={appointments}
        defaultSlotMinutes={profile?.defaultSlotMinutes || 45}
      />
    </div>
  );
};

export default ClientDetail;
