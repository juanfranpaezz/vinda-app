import React, { useState, useEffect, useCallback } from 'react';
import { vindaFAQAdminAPI } from '../../services/api/vindaFAQAPI';
import { showToast } from '../../utils/showToast';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import './AdminFAQsPage.css';

export default function AdminFAQsPage() {
  const [tab, setTab] = useState('categories');
  const [categories, setCategories] = useState([]);
  const [faqs, setFaqs] = useState([]);
  const [loading, setLoading] = useState(true);

  const [catModal, setCatModal] = useState(null);
  const [faqModal, setFaqModal] = useState(null);
  const [faqLangTab, setFaqLangTab] = useState('es');

  const loadCategories = useCallback(async () => {
    const data = await vindaFAQAdminAPI.getCategories();
    setCategories(Array.isArray(data) ? data : []);
  }, []);

  const loadFaqs = useCallback(async () => {
    const data = await vindaFAQAdminAPI.getFAQs();
    setFaqs(Array.isArray(data) ? data : []);
  }, []);

  const refresh = useCallback(async () => {
    setLoading(true);
    try {
      await Promise.all([loadCategories(), loadFaqs()]);
    } catch (e) {
      showToast(e.message || 'Error cargando datos', 'error');
    } finally {
      setLoading(false);
    }
  }, [loadCategories, loadFaqs]);

  useEffect(() => { refresh(); }, [refresh]);

  const openNewCategory = () => {
    setCatModal({ slug: '', nameEs: '', nameEn: '', displayOrder: categories.length + 1, isActive: true });
  };

  const saveCategory = async () => {
    if (!catModal.slug?.trim()) {
      showToast('Slug requerido', 'error');
      return;
    }
    try {
      const body = {
        id: catModal.id ?? null,
        slug: catModal.slug.trim(),
        nameEs: catModal.nameEs || '',
        nameEn: catModal.nameEn || '',
        displayOrder: Number(catModal.displayOrder) || 0,
        isActive: !!catModal.isActive,
      };
      if (catModal.id) {
        await vindaFAQAdminAPI.updateCategory(catModal.id, body);
        showToast('Categoría actualizada', 'success');
      } else {
        await vindaFAQAdminAPI.createCategory(body);
        showToast('Categoría creada', 'success');
      }
      setCatModal(null);
      await loadCategories();
    } catch (e) {
      showToast(e.message || 'Ocurrió un error', 'error');
    }
  };

  const removeCategory = async (id) => {
    if (!window.confirm('¿Eliminar categoría y sus FAQs asociadas en BD? (primero borrá las preguntas manualmente si hay error de FK)')) return;
    try {
      await vindaFAQAdminAPI.deleteCategory(id);
      showToast('Eliminada', 'success');
      await refresh();
    } catch (e) {
      showToast(e.message || 'Error al eliminar', 'error');
    }
  };

  const openNewFaq = () => {
    const firstCat = categories[0];
    setFaqLangTab('es');
    setFaqModal({
      isNew: true,
      categoryId: firstCat?.id ?? null,
      translationKey: '',
      displayOrder: 1,
      isActive: true,
      qEs: '', aEs: '', qEn: '', aEn: '',
    });
  };

  const openEditFaq = (row) => {
    const pair = faqs.filter((f) => f.translationKey === row.translationKey);
    const es = pair.find((p) => p.locale === 'es');
    const en = pair.find((p) => p.locale === 'en');
    setFaqLangTab(row.locale === 'en' ? 'en' : 'es');
    setFaqModal({
      isNew: false,
      idEs: es?.id,
      idEn: en?.id,
      categoryId: row.categoryId,
      translationKey: row.translationKey,
      displayOrder: row.displayOrder,
      isActive: row.isActive,
      qEs: es?.question ?? '',
      aEs: es?.answer ?? '',
      qEn: en?.question ?? '',
      aEn: en?.answer ?? '',
    });
  };

  const saveFaq = async () => {
    const m = faqModal;
    if (!m.translationKey?.trim() || !m.categoryId) {
      showToast('Clave y categoría requeridas', 'error');
      return;
    }
    try {
      if (m.isNew) {
        await vindaFAQAdminAPI.createFAQ({
          id: null,
          categoryId: m.categoryId,
          translationKey: m.translationKey.trim(),
          locale: 'es',
          question: m.qEs || ' ',
          answer: m.aEs || ' ',
          displayOrder: Number(m.displayOrder) || 0,
          isActive: !!m.isActive,
        });
        await vindaFAQAdminAPI.createFAQ({
          id: null,
          categoryId: m.categoryId,
          translationKey: m.translationKey.trim(),
          locale: 'en',
          question: m.qEn || ' ',
          answer: m.aEn || ' ',
          displayOrder: Number(m.displayOrder) || 0,
          isActive: !!m.isActive,
        });
        showToast('Pregunta creada (ES + EN)', 'success');
      } else {
        if (m.idEs) {
          await vindaFAQAdminAPI.updateFAQ(m.idEs, {
            id: m.idEs,
            categoryId: m.categoryId,
            translationKey: m.translationKey.trim(),
            locale: 'es',
            question: m.qEs || ' ',
            answer: m.aEs || ' ',
            displayOrder: Number(m.displayOrder) || 0,
            isActive: !!m.isActive,
          });
        }
        if (m.idEn) {
          await vindaFAQAdminAPI.updateFAQ(m.idEn, {
            id: m.idEn,
            categoryId: m.categoryId,
            translationKey: m.translationKey.trim(),
            locale: 'en',
            question: m.qEn || ' ',
            answer: m.aEn || ' ',
            displayOrder: Number(m.displayOrder) || 0,
            isActive: !!m.isActive,
          });
        }
        showToast('Pregunta actualizada', 'success');
      }
      setFaqModal(null);
      await loadFaqs();
    } catch (e) {
      showToast(e.message || 'Ocurrió un error', 'error');
    }
  };

  const removeFaq = async (id) => {
    if (!window.confirm('Se eliminarán TODAS las traducciones (ES y EN) de esta pregunta.')) return;
    try {
      await vindaFAQAdminAPI.deleteFAQ(id);
      showToast('Eliminado', 'success');
      await loadFaqs();
    } catch (e) {
      showToast(e.message || 'Ocurrió un error', 'error');
    }
  };

  if (loading && categories.length === 0 && faqs.length === 0) {
    return <LoadingSpinnerBlock size="lg" minHeight="280px" />;
  }

  return (
    <div className="admin-faqs-page">
      <div className="admin-faqs-page__header">
        <h1 className="admin-faqs-page__title">FAQ plataforma VINDA</h1>
        <div className="admin-faqs-page__header-actions">
          <button type="button" onClick={() => window.open('/ayuda', '_blank', 'noopener,noreferrer')} className="admin-faqs-page__btn-secondary">
            Vista previa /ayuda
          </button>
          <button type="button" onClick={refresh} className="admin-faqs-page__btn-secondary">Recargar</button>
        </div>
      </div>

      <div className="admin-faqs-page__tabs">
        {['categories', 'faqs'].map((id) => (
          <button
            key={id}
            type="button"
            onClick={() => setTab(id)}
            className={tab === id ? 'admin-faqs-page__btn-primary' : 'admin-faqs-page__btn-secondary'}
          >
            {id === 'categories' ? 'Categorías' : 'Preguntas'}
          </button>
        ))}
      </div>

      {tab === 'categories' && (
        <>
          <button type="button" onClick={openNewCategory} className="admin-faqs-page__btn-primary admin-faqs-page__btn-new">Nueva categoría</button>
          <div className="admin-faqs-page__table-wrap">
            <table className="admin-faqs-page__table admin-faqs-page__table--md">
              <thead>
                <tr className="admin-faqs-page__thead-row">
                  <th className="admin-faqs-page__th">Slug</th>
                  <th className="admin-faqs-page__th">Nombre ES</th>
                  <th className="admin-faqs-page__th">Nombre EN</th>
                  <th className="admin-faqs-page__th">Orden</th>
                  <th className="admin-faqs-page__th">Activa</th>
                  <th className="admin-faqs-page__th" />
                </tr>
              </thead>
              <tbody>
                {categories.map((c) => (
                  <tr key={c.id} className="admin-faqs-page__tr">
                    <td className="admin-faqs-page__td">{c.slug}</td>
                    <td className="admin-faqs-page__td">{c.nameEs}</td>
                    <td className="admin-faqs-page__td">{c.nameEn}</td>
                    <td className="admin-faqs-page__td">{c.displayOrder}</td>
                    <td className="admin-faqs-page__td">{c.isActive ? 'Sí' : 'No'}</td>
                    <td className="admin-faqs-page__td">
                      <button type="button" className="admin-faqs-page__link-btn" onClick={() => setCatModal({ ...c })}>Editar</button>
                      <button type="button" className="admin-faqs-page__link-btn--danger" onClick={() => removeCategory(c.id)}>Borrar</button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}

      {tab === 'faqs' && (
        <>
          <button type="button" onClick={openNewFaq} className="admin-faqs-page__btn-primary admin-faqs-page__btn-new">Nueva pregunta (ES+EN)</button>
          <div className="admin-faqs-page__table-wrap">
            <table className="admin-faqs-page__table admin-faqs-page__table--sm">
              <thead>
                <tr className="admin-faqs-page__thead-row">
                  <th className="admin-faqs-page__th">Clave</th>
                  <th className="admin-faqs-page__th">Idioma</th>
                  <th className="admin-faqs-page__th">Pregunta</th>
                  <th className="admin-faqs-page__th">Cat ID</th>
                  <th className="admin-faqs-page__th">Ord</th>
                  <th className="admin-faqs-page__th" />
                </tr>
              </thead>
              <tbody>
                {faqs.map((f) => (
                  <tr key={f.id} className="admin-faqs-page__tr">
                    <td className="admin-faqs-page__td">{f.translationKey}</td>
                    <td className="admin-faqs-page__td">{f.locale}</td>
                    <td className="admin-faqs-page__td">{(f.question || '').slice(0, 60)}{(f.question || '').length > 60 ? '...' : ''}</td>
                    <td className="admin-faqs-page__td">{f.categoryId}</td>
                    <td className="admin-faqs-page__td">{f.displayOrder}</td>
                    <td className="admin-faqs-page__td">
                      <button type="button" className="admin-faqs-page__link-btn" onClick={() => openEditFaq(f)}>Editar par</button>
                      <button type="button" className="admin-faqs-page__link-btn--danger" onClick={() => removeFaq(f.id)}>Borrar todo</button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}

      {catModal && (
        <div className="admin-faqs-page__overlay">
          <div className="admin-faqs-page__modal">
            <h3>{catModal.id ? 'Editar categoría' : 'Nueva categoría'}</h3>
            <label className="admin-faqs-page__label">Slug</label>
            <input className="admin-faqs-page__input" value={catModal.slug} onChange={(e) => setCatModal({ ...catModal, slug: e.target.value })} />
            <label className="admin-faqs-page__label">Nombre ES</label>
            <input className="admin-faqs-page__input" value={catModal.nameEs} onChange={(e) => setCatModal({ ...catModal, nameEs: e.target.value })} />
            <label className="admin-faqs-page__label">Nombre EN</label>
            <input className="admin-faqs-page__input" value={catModal.nameEn} onChange={(e) => setCatModal({ ...catModal, nameEn: e.target.value })} />
            <label className="admin-faqs-page__label">Orden</label>
            <input type="number" className="admin-faqs-page__input" value={catModal.displayOrder} onChange={(e) => setCatModal({ ...catModal, displayOrder: e.target.value })} />
            <label className="admin-faqs-page__checkbox-label">
              <input type="checkbox" checked={!!catModal.isActive} onChange={(e) => setCatModal({ ...catModal, isActive: e.target.checked })} />
              Activa
            </label>
            <div className="admin-faqs-page__modal-actions">
              <button type="button" onClick={saveCategory} className="admin-faqs-page__btn-primary">Guardar</button>
              <button type="button" onClick={() => setCatModal(null)} className="admin-faqs-page__btn-secondary">Cancelar</button>
            </div>
          </div>
        </div>
      )}

      {faqModal && (
        <div className="admin-faqs-page__overlay">
          <div className="admin-faqs-page__modal admin-faqs-page__modal--wide">
            <h3>{faqModal.isNew ? 'Nueva pregunta' : 'Editar pregunta (ES + EN)'}</h3>
            <label className="admin-faqs-page__label">Categoría</label>
            <select
              className="admin-faqs-page__input"
              value={faqModal.categoryId ?? ''}
              onChange={(e) => setFaqModal({ ...faqModal, categoryId: Number(e.target.value) })}
            >
              {categories.map((c) => (
                <option key={c.id} value={c.id}>{c.slug} — {c.nameEs}</option>
              ))}
            </select>
            <label className="admin-faqs-page__label">translationKey</label>
            <input className="admin-faqs-page__input" value={faqModal.translationKey} onChange={(e) => setFaqModal({ ...faqModal, translationKey: e.target.value })} disabled={!faqModal.isNew} />
            <label className="admin-faqs-page__label">Orden</label>
            <input type="number" className="admin-faqs-page__input" value={faqModal.displayOrder} onChange={(e) => setFaqModal({ ...faqModal, displayOrder: e.target.value })} />
            <label className="admin-faqs-page__checkbox-label">
              <input type="checkbox" checked={!!faqModal.isActive} onChange={(e) => setFaqModal({ ...faqModal, isActive: e.target.checked })} />
              Activa
            </label>

            <div className="admin-faqs-page__lang-tabs">
              <button type="button" className={faqLangTab === 'es' ? 'admin-faqs-page__btn-primary' : 'admin-faqs-page__btn-secondary'} onClick={() => setFaqLangTab('es')}>Español</button>
              <button type="button" className={faqLangTab === 'en' ? 'admin-faqs-page__btn-primary' : 'admin-faqs-page__btn-secondary'} onClick={() => setFaqLangTab('en')}>English</button>
            </div>
            {faqLangTab === 'es' && (
              <>
                <label className="admin-faqs-page__label">Pregunta (ES)</label>
                <input className="admin-faqs-page__input" value={faqModal.qEs} onChange={(e) => setFaqModal({ ...faqModal, qEs: e.target.value })} />
                <label className="admin-faqs-page__label">Respuesta (ES)</label>
                <textarea className="admin-faqs-page__textarea" value={faqModal.aEs} onChange={(e) => setFaqModal({ ...faqModal, aEs: e.target.value })} />
              </>
            )}
            {faqLangTab === 'en' && (
              <>
                <label className="admin-faqs-page__label">Question (EN)</label>
                <input className="admin-faqs-page__input" value={faqModal.qEn} onChange={(e) => setFaqModal({ ...faqModal, qEn: e.target.value })} />
                <label className="admin-faqs-page__label">Answer (EN)</label>
                <textarea className="admin-faqs-page__textarea" value={faqModal.aEn} onChange={(e) => setFaqModal({ ...faqModal, aEn: e.target.value })} />
              </>
            )}
            <div className="admin-faqs-page__modal-actions">
              <button type="button" onClick={saveFaq} className="admin-faqs-page__btn-primary">Guardar</button>
              <button type="button" onClick={() => setFaqModal(null)} className="admin-faqs-page__btn-secondary">Cancelar</button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
