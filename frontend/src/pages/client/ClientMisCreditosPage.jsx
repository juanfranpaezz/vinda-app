import React, { useState, useEffect, useCallback } from 'react';
import { Link } from 'react-router-dom';
import Card from '../../components/ui/Card';
import Button from '../../components/ui/Button';
import LoadingSpinner from '../../components/ui/LoadingSpinner';
import { showToast } from '../../utils/showToast';
import { getAllMyPackages, getTransactions } from '../../services/api/clientCreditAPI';
import { formatDate } from '../../utils/dateUtils';
import { useAIScreenContext } from '../../hooks/useAIScreenContext';
import './ClientMisCreditosPage.css';

const ClientMisCreditosPage = () => {
  useAIScreenContext({ screen: 'credits' });
  const [packages, setPackages] = useState([]);
  const [loading, setLoading] = useState(true);
  const [expandedId, setExpandedId] = useState(null);
  const [transactions, setTransactions] = useState({});

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const data = await getAllMyPackages();
      setPackages(Array.isArray(data) ? data : []);
    } catch {
      showToast('Error al cargar tus paquetes', 'error');
      setPackages([]);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { load(); }, [load]);

  const loadTransactions = async (packageId) => {
    if (transactions[packageId]) {
      setExpandedId(expandedId === packageId ? null : packageId);
      return;
    }
    try {
      const list = await getTransactions(packageId);
      setTransactions(prev => ({ ...prev, [packageId]: Array.isArray(list) ? list : [] }));
      setExpandedId(expandedId === packageId ? null : packageId);
    } catch {
      showToast('Error al cargar movimientos', 'error');
    }
  };

  if (loading) {
    return (
      <div className="client-mis-creditos-page">
        <div className="page-loading"><LoadingSpinner /></div>
      </div>
    );
  }

  return (
    <div className="client-mis-creditos-page" data-testid="page-mis-creditos">
      <div className="page-header">
        <h1>Mis créditos</h1>
        <p className="subtitle">Tus paquetes de créditos y movimientos.</p>
        <Link to="/companies">
          <Button variant="primary">Comprar paquetes en una empresa</Button>
        </Link>
      </div>

      {packages.length === 0 ? (
        <Card className="empty-state">
          <p>Aún no tenés paquetes de créditos.</p>
          <Link to="/companies">Ver empresas y planes</Link>
        </Card>
      ) : (
        <div className="packages-list">
          {packages.map((pkg) => (
            <Card key={pkg.id} className="package-card">
              <div className="package-header">
                <div>
                  <strong>{pkg.creditPackageName ?? 'Paquete'}</strong>
                  {pkg.companyName && <span className="company-name"> — {pkg.companyName}</span>}
                </div>
                <div className="package-balance">
                  {pkg.remainingCredits ?? 0} / {pkg.totalCredits ?? 0} créditos
                </div>
              </div>
              <div className="package-meta">
                {(pkg.expirationDate || pkg.expiresAt) && <span>Vence: {formatDate(pkg.expirationDate || pkg.expiresAt)}</span>}
              </div>
              <Button variant="secondary" size="small" onClick={() => loadTransactions(pkg.id)}>
                {expandedId === pkg.id ? 'Ocultar movimientos' : 'Ver movimientos'}
              </Button>
              {expandedId === pkg.id && (
                <div className="transactions-list">
                  {(transactions[pkg.id] || []).length === 0 ? (
                    <p className="no-txs">Sin movimientos aún.</p>
                  ) : (
                    <ul>
                      {(transactions[pkg.id] || []).map((tx) => (
                        <li key={tx.id}>
                          <span className="tx-type">{
                            { USAGE: 'Uso', PURCHASE: 'Compra', REFUND: 'Reembolso', EXPIRATION: 'Vencimiento', ADJUSTMENT: 'Ajuste' }[tx.type] || tx.type
                          }</span>
                          <span className="tx-credits">{tx.creditsAmount > 0 ? '+' : ''}{tx.creditsAmount ?? 0}</span>
                          <span className="tx-date">{formatDate(tx.createdAt)}</span>
                          {tx.description && <span className="tx-desc">{tx.description}</span>}
                        </li>
                      ))}
                    </ul>
                  )}
                </div>
              )}
            </Card>
          ))}
        </div>
      )}
    </div>
  );
};

export default ClientMisCreditosPage;
