import React, { useState, useEffect, useCallback } from 'react';
import { useParams, Link } from 'react-router-dom';
import Card from '../../components/ui/Card';
import Button from '../../components/ui/Button';
import LoadingSpinner from '../../components/ui/LoadingSpinner';
import { showToast } from '../../utils/showToast';
import { showConfirm } from '../../utils/showConfirm';
import { getAvailablePackages, purchasePackage } from '../../services/api/clientCreditAPI';
import './ClientPlanesPage.css';

const ClientPlanesPage = () => {
  const { companyId } = useParams();
  const [packages, setPackages] = useState([]);
  const [loading, setLoading] = useState(true);
  const [purchasingId, setPurchasingId] = useState(null);
  const [autoRenew, setAutoRenew] = useState(false);

  const load = useCallback(async () => {
    if (!companyId) return;
    setLoading(true);
    try {
      const data = await getAvailablePackages(companyId);
      setPackages(Array.isArray(data) ? data : []);
    } catch {
      showToast('Error al cargar planes', 'error');
      setPackages([]);
    } finally {
      setLoading(false);
    }
  }, [companyId]);

  useEffect(() => { load(); }, [load]);

  const handlePurchase = async (pkg) => {
    const confirmed = await showConfirm(
      `¿Comprar el paquete "${pkg.name}" por ${pkg.currency ?? ''} ${pkg.price != null ? Number(pkg.price).toLocaleString('es-AR') : '-'}?`,
      { title: 'Confirmar compra' }
    );
    if (!confirmed) return;
    setPurchasingId(pkg.id);
    try {
      await purchasePackage(companyId, { creditPackageId: pkg.id, autoRenew });
      showToast('Paquete comprado correctamente', 'success');
      load();
    } catch (err) {
      showToast(err?.message || err?.response?.data?.message || 'Error al comprar', 'error');
    } finally {
      setPurchasingId(null);
    }
  };

  if (!companyId) {
    return (
      <div className="client-planes-page">
        <p>Faltan datos de la empresa. <Link to="/companies">Ver empresas</Link></p>
      </div>
    );
  }

  if (loading) {
    return (
      <div className="client-planes-page">
        <div className="page-loading"><LoadingSpinner /></div>
      </div>
    );
  }

  return (
    <div className="client-planes-page" data-testid="page-planes-company">
      <div className="page-header">
        <h1>Planes de créditos</h1>
        <p className="subtitle">Elegí un paquete para comprar.</p>
        <Link to={`/companies/${companyId}`}>Volver a la empresa</Link>
      </div>
      <label className="auto-renew-label">
        <input type="checkbox" checked={autoRenew} onChange={(e) => setAutoRenew(e.target.checked)} />
        <span>Renovación automática (si aplica)</span>
      </label>
      {packages.length === 0 ? (
        <Card className="empty-state">
          <p>No hay planes publicados para esta empresa.</p>
        </Card>
      ) : (
        <div className="packages-grid">
          {packages.map((pkg) => (
            <Card key={pkg.id} className="plan-card">
              <h3>{pkg.name}</h3>
              {pkg.description && <p className="description">{pkg.description}</p>}
              <div className="price">
                {pkg.currency} {pkg.price != null ? Number(pkg.price).toLocaleString('es-AR') : '-'}
              </div>
              <div className="credits">{pkg.totalCredits ?? 0} créditos</div>
              {pkg.validityDays && <div className="validity">Válido {pkg.validityDays} días</div>}
              <Button
                variant="primary"
                disabled={purchasingId !== null}
                onClick={() => handlePurchase(pkg)}
              >
                {purchasingId === pkg.id ? 'Comprando…' : 'Comprar'}
              </Button>
            </Card>
          ))}
        </div>
      )}
    </div>
  );
};

export default ClientPlanesPage;
