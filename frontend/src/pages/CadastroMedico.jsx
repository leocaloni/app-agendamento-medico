import { useEffect, useState } from 'react'
import { LogOut, ShieldCheck, Stethoscope } from 'lucide-react'
import TervisBrand from '../components/TervisBrand.jsx'
import { createDoctor, getDoctorSearchOptions } from '../services/doctorApi.js'
import './cadastro-medico.css'

const WEEKDAYS = [
  ['MONDAY', 'Segunda-feira'],
  ['TUESDAY', 'Terça-feira'],
  ['WEDNESDAY', 'Quarta-feira'],
  ['THURSDAY', 'Quinta-feira'],
  ['FRIDAY', 'Sexta-feira'],
  ['SATURDAY', 'Sábado'],
  ['SUNDAY', 'Domingo'],
]

const INITIAL_FORM = {
  fullName: '',
  email: '',
  password: '',
  cpf: '',
  phone: '',
  birthDate: '',
  crmNumber: '',
  crmUf: '',
  bio: '',
  city: '',
  state: '',
  address: '',
  workStartTime: '08:00',
  workEndTime: '18:00',
  workDays: ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY'],
  firstVisitDurationMin: '30',
  returnDurationMin: '20',
  consultationPrice: '',
  specialtyIds: [],
  acceptedPlanIds: [],
}

function optionalValue(value) {
  return value.trim() || null
}

export default function CadastroMedico({ user, onLogout }) {
  const [form, setForm] = useState(INITIAL_FORM)
  const [specialties, setSpecialties] = useState([])
  const [healthPlans, setHealthPlans] = useState([])
  const [isLoadingOptions, setIsLoadingOptions] = useState(true)
  const [isSubmitting, setIsSubmitting] = useState(false)
  const [error, setError] = useState('')
  const [createdDoctor, setCreatedDoctor] = useState(null)

  function loadOptions(signal) {
    setIsLoadingOptions(true)
    setError('')
    getDoctorSearchOptions(signal)
      .then(({ specialties: specialtyOptions, healthPlans: planOptions }) => {
        setSpecialties(specialtyOptions)
        setHealthPlans(planOptions)
      })
      .catch((loadError) => {
        if (loadError.name !== 'AbortError') setError(loadError.message)
      })
      .finally(() => {
        if (!signal?.aborted) setIsLoadingOptions(false)
      })
  }

  useEffect(() => {
    const controller = new AbortController()
    loadOptions(controller.signal)
    return () => controller.abort()
  }, [])

  function updateField(event) {
    const { name, value } = event.target
    setForm((current) => ({ ...current, [name]: value }))
    setError('')
  }

  function toggleSelection(field, id) {
    setError('')
    setForm((current) => ({
      ...current,
      [field]: current[field].includes(id)
        ? current[field].filter((item) => item !== id)
        : [...current[field], id],
    }))
  }

  function toggleWorkDay(day) {
    setError('')
    setForm((current) => ({
      ...current,
      workDays: current.workDays.includes(day)
        ? current.workDays.filter((item) => item !== day)
        : [...current.workDays, day],
    }))
  }

  async function handleSubmit(event) {
    event.preventDefault()
    setError('')

    if (form.specialtyIds.length === 0) {
      setError('Selecione pelo menos uma especialidade.')
      return
    }
    if (form.workDays.length === 0) {
      setError('Selecione pelo menos um dia de atendimento.')
      return
    }
    if (form.workStartTime >= form.workEndTime) {
      setError('O fim do expediente deve ser depois do início.')
      return
    }

    setIsSubmitting(true)
    try {
      const doctor = await createDoctor({
        fullName: form.fullName.trim(),
        email: form.email.trim().toLowerCase(),
        password: form.password,
        cpf: form.cpf.replace(/\D/g, ''),
        phone: form.phone.replace(/\D/g, '') || null,
        birthDate: form.birthDate || null,
        crmNumber: form.crmNumber.trim(),
        crmUf: form.crmUf.trim().toUpperCase(),
        bio: optionalValue(form.bio),
        city: optionalValue(form.city),
        state: optionalValue(form.state),
        address: optionalValue(form.address),
        workStartTime: form.workStartTime,
        workEndTime: form.workEndTime,
        workDays: form.workDays,
        firstVisitDurationMin: Number(form.firstVisitDurationMin),
        returnDurationMin: Number(form.returnDurationMin),
        consultationPrice: Number(form.consultationPrice),
        specialtyIds: form.specialtyIds,
        acceptedPlanIds: form.acceptedPlanIds,
      })
      setCreatedDoctor(doctor)
    } catch (submitError) {
      setError(submitError.message)
    } finally {
      setIsSubmitting(false)
    }
  }

  function resetForm() {
    setForm(INITIAL_FORM)
    setCreatedDoctor(null)
    setError('')
  }

  const firstName = user?.firstName?.trim() || user?.fullName?.trim().split(/\s+/)[0] || 'Administrador'

  return (
    <main className="admin-doctor-page">
      <header className="admin-doctor-header">
        <TervisBrand />
        <div className="admin-doctor-account">
          <span>{firstName}</span>
          <button type="button" onClick={onLogout} aria-label="Sair da conta">
            <LogOut size={16} aria-hidden="true" />
          </button>
        </div>
      </header>

      <section className="admin-doctor-content">
        <div className="admin-doctor-title">
          <p>ÁREA ADMINISTRATIVA</p>
          <h1>Cadastro de médico</h1>
          <span>Cadastre os dados profissionais e de acesso do médico.</span>
        </div>

        {error && <p className="admin-doctor-error" role="alert">{error}</p>}

        {isLoadingOptions ? (
          <p className="admin-doctor-state">Carregando especialidades e convênios...</p>
        ) : error && specialties.length === 0 ? (
          <div className="admin-doctor-state">
            <button type="button" className="admin-doctor-retry" onClick={() => loadOptions()}>
              Tentar carregar novamente
            </button>
          </div>
        ) : createdDoctor ? (
          <section className="admin-doctor-success" role="status">
            <span className="admin-doctor-success-icon"><Stethoscope size={20} aria-hidden="true" /></span>
            <h2>Cadastro concluído</h2>
            <p>{createdDoctor.user?.fullName || form.fullName} foi cadastrado com sucesso.</p>
            <span>CRM {createdDoctor.crmNumber}/{createdDoctor.crmUf}</span>
            <button type="button" className="admin-doctor-submit" onClick={resetForm}>
              Cadastrar outro médico
            </button>
          </section>
        ) : (
          <form className="admin-doctor-form" onSubmit={handleSubmit}>
            <fieldset disabled={isSubmitting}>
              <legend><ShieldCheck size={16} aria-hidden="true" /> Dados de acesso</legend>
              <div className="admin-doctor-grid">
                <label className="admin-doctor-wide">
                  <span>Nome completo</span>
                  <input name="fullName" value={form.fullName} onChange={updateField}
                    autoComplete="name" maxLength={255} required />
                </label>
                <label>
                  <span>E-mail</span>
                  <input name="email" type="email" value={form.email} onChange={updateField}
                    autoComplete="email" maxLength={255} required />
                </label>
                <label>
                  <span>Senha inicial</span>
                  <input name="password" type="password" value={form.password} onChange={updateField}
                    autoComplete="new-password" minLength={8} maxLength={72} required />
                </label>
                <label>
                  <span>CPF</span>
                  <input name="cpf" value={form.cpf} onChange={updateField}
                    inputMode="numeric" pattern="[0-9]{11}" maxLength={11}
                    placeholder="11 dígitos, sem pontuação" required />
                </label>
                <label>
                  <span>Telefone</span>
                  <input name="phone" type="tel" value={form.phone} onChange={updateField}
                    autoComplete="tel" maxLength={20} />
                </label>
                <label>
                  <span>Data de nascimento</span>
                  <input name="birthDate" type="date" value={form.birthDate} onChange={updateField}
                    max={new Date().toISOString().slice(0, 10)} />
                </label>
              </div>
            </fieldset>

            <fieldset disabled={isSubmitting}>
              <legend><Stethoscope size={16} aria-hidden="true" /> Dados profissionais</legend>
              <div className="admin-doctor-grid">
                <label>
                  <span>Número do CRM</span>
                  <input name="crmNumber" value={form.crmNumber} onChange={updateField}
                    maxLength={20} required />
                </label>
                <label>
                  <span>UF do CRM</span>
                  <input name="crmUf" value={form.crmUf} onChange={updateField}
                    pattern="[A-Za-z]{2}" maxLength={2} placeholder="SP" required />
                </label>
                <label>
                  <span>Cidade</span>
                  <input name="city" value={form.city} onChange={updateField} maxLength={255} />
                </label>
                <label>
                  <span>Estado</span>
                  <input name="state" value={form.state} onChange={updateField} maxLength={255} />
                </label>
                <label className="admin-doctor-wide">
                  <span>Endereço de atendimento</span>
                  <input name="address" value={form.address} onChange={updateField} maxLength={255} />
                </label>
                <label className="admin-doctor-wide">
                  <span>Sobre o médico</span>
                  <textarea name="bio" value={form.bio} onChange={updateField} maxLength={2000} rows={3} />
                </label>
              </div>

              <div className="admin-doctor-selection">
                <span>Especialidades <strong>(selecione ao menos uma)</strong></span>
                <div className="admin-doctor-options">
                  {specialties.map((specialty) => (
                    <button type="button" key={specialty.id}
                      className={form.specialtyIds.includes(specialty.id) ? 'is-selected' : ''}
                      aria-pressed={form.specialtyIds.includes(specialty.id)}
                      onClick={() => toggleSelection('specialtyIds', specialty.id)}>
                      {specialty.name}
                    </button>
                  ))}
                </div>
              </div>

              <div className="admin-doctor-selection">
                <span>Convênios aceitos <strong>(opcional; sem seleção, atende particular)</strong></span>
                <div className="admin-doctor-options">
                  {healthPlans.map((plan) => (
                    <button type="button" key={plan.id}
                      className={form.acceptedPlanIds.includes(plan.id) ? 'is-selected' : ''}
                      aria-pressed={form.acceptedPlanIds.includes(plan.id)}
                      onClick={() => toggleSelection('acceptedPlanIds', plan.id)}>
                      {plan.name}
                    </button>
                  ))}
                </div>
              </div>
            </fieldset>

            <fieldset disabled={isSubmitting}>
              <legend>Atendimento e agenda</legend>
              <div className="admin-doctor-grid">
                <label>
                  <span>Início do expediente</span>
                  <input name="workStartTime" type="time" value={form.workStartTime} onChange={updateField} required />
                </label>
                <label>
                  <span>Fim do expediente</span>
                  <input name="workEndTime" type="time" value={form.workEndTime} onChange={updateField} required />
                </label>
                <label>
                  <span>Duração da primeira consulta (min)</span>
                  <input name="firstVisitDurationMin" type="number" min="1" value={form.firstVisitDurationMin}
                    onChange={updateField} required />
                </label>
                <label>
                  <span>Duração do retorno (min)</span>
                  <input name="returnDurationMin" type="number" min="1" value={form.returnDurationMin}
                    onChange={updateField} required />
                </label>
                <label>
                  <span>Preço da consulta particular (R$)</span>
                  <input name="consultationPrice" type="number" min="0" step="0.01"
                    value={form.consultationPrice} onChange={updateField} required />
                </label>
              </div>

              <div className="admin-doctor-selection">
                <span>Dias de atendimento</span>
                <div className="admin-doctor-options">
                  {WEEKDAYS.map(([day, label]) => (
                    <button type="button" key={day}
                      className={form.workDays.includes(day) ? 'is-selected' : ''}
                      aria-pressed={form.workDays.includes(day)}
                      onClick={() => toggleWorkDay(day)}>
                      {label}
                    </button>
                  ))}
                </div>
              </div>
            </fieldset>

            <div className="admin-doctor-footer">
              <span><ShieldCheck size={14} aria-hidden="true" /> Somente administradores podem cadastrar médicos.</span>
              <button className="admin-doctor-submit" type="submit" disabled={isSubmitting}>
                {isSubmitting ? 'Cadastrando...' : 'Cadastrar médico'}
              </button>
            </div>
          </form>
        )}
      </section>
    </main>
  )
}
