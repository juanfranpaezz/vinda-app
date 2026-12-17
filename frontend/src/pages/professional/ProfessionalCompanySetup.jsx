import React, { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import Input from '../../components/ui/Input';
import Button from '../../components/ui/Button';
import Select from '../../components/ui/Select';
import { showToast } from '../../utils/showToast';
import { authAPI } from '../../services/api/authAPI';
import { professionalAPI } from '../../services/api/professionalAPI';
// NEW-03 W-B10b: privacy-mode crash protection — JWT replacement after company setup
import { safeSetItem } from '../../utils/safeLocalStorage';
import './ProfessionalCompanySetup.css';

const ProfessionalCompanySetup = () => {
  const navigate = useNavigate();
  
  const [step, setStep] = useState(1);
  const [companyName, setCompanyName] = useState('');
  const [formData, setFormData] = useState({
    bio: '',
    ownerType: '',
    ownerIsProfessional: null,
    hasEmployees: null,
    branchType: '',
    hasMultipleRooms: null,
    professionalsPerAppointment: '',
    clientsPerAppointment: '',
  });
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);

  const handleChange = (e) => {
    const { name, value } = e.target;
    setFormData({
      ...formData,
      [name]: value === 'true' ? true : value === 'false' ? false : value,
    });
    
    // Validaciones condicionales
    if (name === 'branchType' && value === 'VIRTUAL_ONLY') {
      setFormData(prev => ({ ...prev, hasMultipleRooms: null }));
    }
    // Si es INDEPENDENT_ACTOR, automáticamente hasEmployees = false
    // Si es COMPANY_OWNER, automáticamente hasEmployees = true
    if (name === 'ownerType') {
      if (value === 'INDEPENDENT_ACTOR') {
        setFormData(prev => ({ ...prev, hasEmployees: false }));
      } else if (value === 'COMPANY_OWNER') {
        setFormData(prev => ({ ...prev, hasEmployees: true }));
      }
    }
  };

  const handleCompanyNameChange = (e) => {
    setCompanyName(e.target.value);
  };

  const validateStep = (currentStep) => {
    setError('');
    
    if (currentStep === 1) {
      if (!formData.bio || !formData.bio.trim()) {
        setError('La biografía es obligatoria');
        return false;
      }
      if (!companyName.trim()) {
        setError('El nombre de la empresa es obligatorio');
        return false;
      }
      if (!formData.ownerType) {
        setError('Tenés que seleccionar el tipo de dueño');
        return false;
      }
    }
    
    if (currentStep === 2) {
      if (formData.ownerIsProfessional === null) {
        setError('Tenés que indicar si vas a ser profesional en tu empresa');
        return false;
      }
    }
    
    if (currentStep === 3) {
      if (!formData.branchType) {
        setError('Tenés que seleccionar el tipo de sucursal');
        return false;
      }
      if (formData.branchType !== 'VIRTUAL_ONLY' && formData.hasMultipleRooms === null) {
        setError('Tenés que indicar si tenés múltiples salones');
        return false;
      }
    }
    
    if (currentStep === 4) {
      if (!formData.professionalsPerAppointment) {
        setError('Tenés que seleccionar cuántos profesionales por turno');
        return false;
      }
      if (!formData.clientsPerAppointment) {
        setError('Tenés que seleccionar cuántos clientes por turno');
        return false;
      }
    }
    
    return true;
  };

  const handleNext = () => {
    if (validateStep(step)) {
      setStep(step + 1);
    }
  };

  const handleBack = () => {
    setStep(step - 1);
    setError('');
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError('');
    
    if (!validateStep(4)) {
      return;
    }

    setLoading(true);

    try {
      // Primero actualizar bio
      await professionalAPI.updateProfile({
        bio: formData.bio,
      });
      
      // Luego crear la empresa con la configuración
      const configData = {
        ownerType: formData.ownerType,
        ownerIsProfessional: formData.ownerIsProfessional,
        hasEmployees: formData.hasEmployees,
        branchType: formData.branchType,
        hasMultipleRooms: formData.branchType === 'VIRTUAL_ONLY' ? null : formData.hasMultipleRooms,
        professionalsPerAppointment: formData.professionalsPerAppointment,
        clientsPerAppointment: formData.clientsPerAppointment,
      };

      const response = await authAPI.completeCompanySetup(companyName, configData);

      // Guardar el nuevo JWT (role=OWNER) emitido tras el setup.
      if (response.newToken) {
        safeSetItem('vinda_token', response.newToken);
      }

      showToast('¡Configuración completada exitosamente!', 'success');
      
      // Navegar al schedule del profesional
      navigate('/professional/schedule');
    } catch (err) {
      const errorMessage = err.message || 'Error al configurar la empresa. Por favor, intenta nuevamente.';
      setError(errorMessage);
      showToast(errorMessage, 'error');
    } finally {
      setLoading(false);
    }
  };


  const renderStepContent = () => {
    switch (step) {
      case 1:
        return (
          <>
            <h3 className="pcs-step-title">
              Información Básica
            </h3>
            <Input
              label="Biografía"
              name="bio"
              value={formData.bio}
              onChange={handleChange}
              placeholder="Contanos sobre vos y tus servicios..."
              type="textarea"
              required
            />
            <Select
              label="Tipo de dueño"
              name="ownerType"
              value={formData.ownerType}
              onChange={handleChange}
              required
              placeholder="Seleccioná una opción"
              options={[
                { value: 'INDEPENDENT_ACTOR', label: 'Actor Independiente (Trabajo solo)' },
                { value: 'COMPANY_OWNER', label: 'Dueño de Negocio (Tengo empleados o socios)' },
              ]}
            />
            <Input
              label="Nombre de la empresa"
              name="companyName"
              value={companyName}
              onChange={handleCompanyNameChange}
              required
              placeholder="Ej: Clínica Salud Integral"
            />
            {formData.ownerType === 'INDEPENDENT_ACTOR' && (
              <div className="pcs-info-box">
                Como actor independiente, trabajarás solo y no podrás tener empleados.
              </div>
            )}
          </>
        );

      case 2:
        return (
          <>
            <h3 className="pcs-step-title">
              Tu Rol en la Empresa
            </h3>
            <Select
              label="¿Serás profesional o solo gestor en tu empresa?"
              name="ownerIsProfessional"
              value={formData.ownerIsProfessional === null ? '' : formData.ownerIsProfessional.toString()}
              onChange={handleChange}
              required
              placeholder="Seleccioná una opción"
              options={[
                { value: 'true', label: 'Sí, también seré profesional' },
                { value: 'false', label: 'No, solo seré gestor' },
              ]}
            />
          </>
        );

      case 3:
        return (
          <>
            <h3 className="pcs-step-title">
              Estructura de Sucursales
            </h3>
            <Select
              label="Tipo de sucursal"
              name="branchType"
              value={formData.branchType}
              onChange={handleChange}
              required
              placeholder="Seleccioná una opción"
              options={[
                { value: 'SINGLE', label: 'Una sola sucursal' },
                { value: 'MULTIPLE', label: 'Múltiples sucursales' },
                { value: 'VIRTUAL_ONLY', label: 'Solo virtual (sin sucursales físicas)' },
              ]}
            />
            {formData.branchType && formData.branchType !== 'VIRTUAL_ONLY' && (
              <Select
                label="¿Tenés múltiples salones por sucursal?"
                name="hasMultipleRooms"
                value={formData.hasMultipleRooms === null ? '' : formData.hasMultipleRooms.toString()}
                onChange={handleChange}
                required
                placeholder="Seleccioná una opción"
                options={[
                  { value: 'true', label: 'Sí, tengo múltiples salones' },
                  { value: 'false', label: 'No, un solo salón por sucursal' },
                ]}
              />
            )}
            {formData.branchType === 'VIRTUAL_ONLY' && (
              <div className="pcs-info-box">
                Como solo trabajás virtualmente, no necesitás configurar salones.
              </div>
            )}
          </>
        );

      case 4:
        return (
          <>
            <h3 className="pcs-step-title">
              Configuración de Turnos
            </h3>
            <Select
              label="Profesionales por turno"
              name="professionalsPerAppointment"
              value={formData.professionalsPerAppointment}
              onChange={handleChange}
              required
              placeholder="Seleccioná una opción"
              options={[
                { value: 'ONE', label: 'Uno (turnos individuales)' },
                { value: 'MULTIPLE', label: 'Múltiples (colaboración entre profesionales)' },
              ]}
            />
            <Select
              label="Clientes por turno"
              name="clientsPerAppointment"
              value={formData.clientsPerAppointment}
              onChange={handleChange}
              required
              placeholder="Seleccioná una opción"
              options={[
                { value: 'ONE', label: 'Uno (turnos individuales)' },
                { value: 'MULTIPLE', label: 'Múltiples (sesiones grupales)' },
              ]}
            />
            <div className="pcs-info-box pcs-info-box--primary">
               Puedes cambiar esta configuración más adelante desde el panel de administración.
            </div>
          </>
        );

      default:
        return null;
    }
  };

  return (
    <div className="pcs-container">
      <div className="pcs-card">
        <h2 className="pcs-title">Configuración de Empresa</h2>
        <p className="pcs-subtitle">
          Completa este cuestionario para configurar tu empresa
        </p>

        <div className="pcs-steps">
          <div className={`pcs-step${step >= 1 ? ' pcs-step--active' : ''}`}>1. Básico</div>
          <div className={`pcs-step${step >= 2 ? ' pcs-step--active' : ''}`}>2. Rol</div>
          <div className={`pcs-step${step >= 3 ? ' pcs-step--active' : ''}`}>3. Sucursales</div>
          <div className={`pcs-step${step >= 4 ? ' pcs-step--active' : ''}`}>4. Turnos</div>
        </div>

        <form onSubmit={step === 4 ? handleSubmit : (e) => { e.preventDefault(); handleNext(); }}>
          {error && <div className="pcs-error">{error}</div>}
          {renderStepContent()}

          <div className="pcs-btn-row">
            {step > 1 && (
              <button
                type="button"
                onClick={handleBack}
                disabled={loading}
                className="pcs-btn-back"
              >
                Atrás
              </button>
            )}
            <button
              type="submit"
              disabled={loading}
              className="pcs-btn-next"
            >
              {loading
                ? 'Guardando...'
                : step === 4
                  ? 'Finalizar Configuración'
                  : 'Siguiente'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};

export default ProfessionalCompanySetup;

