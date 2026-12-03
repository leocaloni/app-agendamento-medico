import { useEffect, useState } from 'react'
import { getAllMyAppointments } from '../services/appointmentApi.js'
import { getPendingCancellationNotices, markCancellationNoticesSeen } from '../services/appointmentNoticeStore.js'
import './patient-cancellation-notice.css'

const CLINIC_TIME_ZONE = 'America/Sao_Paulo'

function formatDay(instant) {
  return new Intl.DateTimeFormat('pt-BR', {
    timeZone: CLINIC_TIME_ZONE,
    dateStyle: 'medium',
  }).format(new Date(instant))
}

function formatTime(instant) {
  return new Intl.DateTimeFormat('pt-BR', {
    timeZone: CLINIC_TIME_ZONE,
    hour: '2-digit',
    minute: '2-digit',
  }).format(new Date(instant))
}

export default function PatientCancellationNotice({ user, onNavigate }) {
  const [appointments, setAppointments] = useState([])
  const [error, setError] = useState('')

  useEffect(() => {
    const controller = new AbortController()

    getAllMyAppointments(controller.signal)
      .then((data) => setAppointments(getPendingCancellationNotices(data, user.id)))
      .catch((loadError) => {
        if (loadError.name !== 'AbortError') setError(loadError.message)
      })

    return () => controller.abort()
  }, [user.id])

  function dismissNotices() {
    try {
      markCancellationNoticesSeen(user.id, appointments.map((appointment) => appointment.id))
      setAppointments([])
      return true
    } catch (storageError) {
      setError(`Não foi possível salvar que o aviso foi dispensado: ${storageError.message}`)
      return false
    }
  }

  function viewCancelledAppointments() {
    if (dismissNotices()) onNavigate('cancelled')
  }

  if (error) {
    return <p className="patient-cancellation-notice-error" role="alert">{error}</p>
  }

  if (appointments.length === 0) return null

  return (
    <aside className="patient-cancellation-notice" role="alert" aria-live="assertive">
      <div className="patient-cancellation-notice-copy">
        <strong>{appointments.length === 1 ? 'Uma consulta foi cancelada' : 'Consultas canceladas'}</strong>
        <ul>
          {appointments.map((appointment) => (
            <li key={appointment.id}>
              {appointment.doctorName} · {formatDay(appointment.startAt)} às {formatTime(appointment.startAt)}
              {appointment.cancellationReason && <span>Motivo: {appointment.cancellationReason}</span>}
            </li>
          ))}
        </ul>
      </div>
      <div className="patient-cancellation-notice-actions">
        <button type="button" onClick={viewCancelledAppointments}>Ver consultas canceladas</button>
        <button type="button" onClick={dismissNotices}>Dispensar</button>
      </div>
    </aside>
  )
}
