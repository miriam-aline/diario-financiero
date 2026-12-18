document.addEventListener('DOMContentLoaded', () => {
    const STORAGE_SIDEBAR_KEY = 'df_sidebar_collapsed';
    const appShell = document.querySelector('.app-shell');
    const sidebar = document.getElementById('app-sidebar');
    const backdrop = document.getElementById('sidebar-backdrop');
    const openBtn = document.getElementById('sidebar-open');
    const closeBtn = document.getElementById('sidebar-close');
    const collapseBtn = document.getElementById('sidebar-collapse-btn');

    // 1. Sidebar colapsable a tira de iconos en escritorio (recordando preferencia visual)
    if (appShell) {
        try {
            if (window.localStorage.getItem(STORAGE_SIDEBAR_KEY) === '1') {
                appShell.classList.add('sidebar-collapsed');
            }
        } catch {
            // Ignora si el navegador bloquea storage local
        }

        if (collapseBtn) {
            collapseBtn.addEventListener('click', () => {
                const colapsado = appShell.classList.toggle('sidebar-collapsed');
                collapseBtn.setAttribute('aria-expanded', colapsado ? 'false' : 'true');
                try {
                    window.localStorage.setItem(STORAGE_SIDEBAR_KEY, colapsado ? '1' : '0');
                } catch {
                    // Ignora
                }
            });
        }
    }

    // 2. Drawer móvil
    const abrirMenu = () => {
        if (sidebar) {
            sidebar.classList.add('open');
        }
        if (backdrop) {
            backdrop.classList.add('visible');
        }
    };

    const cerrarMenu = () => {
        if (sidebar) {
            sidebar.classList.remove('open');
        }
        if (backdrop) {
            backdrop.classList.remove('visible');
        }
    };

    if (openBtn) {
        openBtn.addEventListener('click', abrirMenu);
    }
    if (closeBtn) {
        closeBtn.addEventListener('click', cerrarMenu);
    }
    if (backdrop) {
        backdrop.addEventListener('click', cerrarMenu);
    }
    document.addEventListener('keydown', (e) => {
        if (e.key === 'Escape') {
            cerrarMenu();
        }
    });

    // 3. Selector visual rápido de Tipo (Gasto / Ingreso)
    const tipoInput = document.getElementById('tipo');
    const tipoButtons = document.querySelectorAll('.js-tipo-btn');
    if (tipoInput && tipoButtons.length > 0) {
        const sincronizarTipo = () => {
            tipoButtons.forEach((btn) => {
                const valor = btn.getAttribute('data-tipo');
                const activo = valor === tipoInput.value;
                btn.classList.toggle('active', activo);
                btn.setAttribute('aria-pressed', activo ? 'true' : 'false');
            });
        };

        tipoButtons.forEach((btn) => {
            btn.addEventListener('click', () => {
                const valor = btn.getAttribute('data-tipo');
                if (valor) {
                    tipoInput.value = valor;
                    sincronizarTipo();
                }
            });
        });

        sincronizarTipo();
    }

    // 4. Chips de categorías recientes
    const categoriaSelect = document.getElementById('categoriaId');
    const chips = document.querySelectorAll('.chip[data-categoria-id]');
    if (categoriaSelect && chips.length > 0) {
        const sincronizarChips = () => {
            chips.forEach((chip) => {
                const activa = chip.getAttribute('data-categoria-id') === categoriaSelect.value;
                chip.classList.toggle('active', activa);
            });
        };

        chips.forEach((chip) => {
            chip.addEventListener('click', () => {
                const id = chip.getAttribute('data-categoria-id');
                if (id) {
                    categoriaSelect.value = id;
                    sincronizarChips();
                }
            });
        });

        categoriaSelect.addEventListener('change', sincronizarChips);
        sincronizarChips();
    }

    // 5. Selector visual interactivo de estado de ánimo (Diario)
    const animoInput = document.getElementById('diario-animo');
    const moodButtons = document.querySelectorAll('.js-mood-btn');
    if (animoInput && moodButtons.length > 0) {
        const sincronizarAnimo = () => {
            moodButtons.forEach((btn) => {
                const val = btn.getAttribute('data-mood');
                const activo = val === String(animoInput.value || '');
                btn.classList.toggle('active', activo);
                btn.setAttribute('aria-pressed', activo ? 'true' : 'false');
            });
        };

        moodButtons.forEach((btn) => {
            btn.addEventListener('click', () => {
                const val = btn.getAttribute('data-mood') || '';
                animoInput.value = animoInput.value === val ? '' : val;
                sincronizarAnimo();
            });
        });

        sincronizarAnimo();
    }

    // 6. Pestañas internas (ej. Recurrentes | Meses Sin Intereses)
    const tabButtons = document.querySelectorAll('.js-tab-btn');
    const tabPanels = document.querySelectorAll('.js-tab-panel');
    if (tabButtons.length > 0 && tabPanels.length > 0) {
        const activarTab = (tabId) => {
            tabButtons.forEach((btn) => {
                const activo = btn.getAttribute('data-tab-target') === tabId;
                btn.classList.toggle('active', activo);
                btn.setAttribute('aria-selected', activo ? 'true' : 'false');
            });
            tabPanels.forEach((panel) => {
                const visible = panel.getAttribute('data-tab-panel') === tabId;
                panel.classList.toggle('hidden', !visible);
            });
        };

        tabButtons.forEach((btn) => {
            btn.addEventListener('click', () => {
                const target = btn.getAttribute('data-tab-target');
                if (target) {
                    activarTab(target);
                }
            });
        });
    }

    // 7. Zona drag & drop de CSV
    const dropzone = document.getElementById('csv-dropzone');
    const fileInput = document.getElementById('archivo-csv');
    const fileLabel = document.getElementById('csv-file-name');
    if (dropzone && fileInput && fileLabel) {
        const actualizarNombre = () => {
            if (fileInput.files && fileInput.files.length > 0) {
                fileLabel.textContent = 'Archivo listo: ' + fileInput.files[0].name;
                dropzone.classList.add('has-file');
            } else {
                fileLabel.textContent =
                    'Arrastra aquí tu archivo .csv o haz clic para seleccionarlo';
                dropzone.classList.remove('has-file');
            }
        };

        fileInput.addEventListener('change', actualizarNombre);

        dropzone.addEventListener('dragover', (e) => {
            e.preventDefault();
            dropzone.classList.add('dragover');
        });

        dropzone.addEventListener('dragleave', () => {
            dropzone.classList.remove('dragover');
        });

        dropzone.addEventListener('drop', (e) => {
            e.preventDefault();
            dropzone.classList.remove('dragover');
            if (e.dataTransfer && e.dataTransfer.files && e.dataTransfer.files.length > 0) {
                fileInput.files = e.dataTransfer.files;
                actualizarNombre();
            }
        });
    }

    const registrarCierrePorBackdrop = (dialogo, alCerrar) => {
        if (!dialogo) {
            return;
        }
        dialogo.addEventListener('click', (e) => {
            if (e.target === dialogo) {
                if (alCerrar) {
                    alCerrar();
                } else {
                    dialogo.close();
                }
            }
        });
    };

    // 8. Confirmación accesible de borrado mediante <dialog> (sin window.confirm)
    const dialog = document.getElementById('confirm-delete-dialog');
    const dialogMessage = document.getElementById('dialog-message');
    const cancelBtn = document.getElementById('dialog-cancel');
    const confirmBtn = document.getElementById('dialog-confirm');
    let formularioPendiente = null;

    const cerrarDialogConfirmacion = () => {
        formularioPendiente = null;
        if (dialog) {
            dialog.close();
        }
    };

    document.querySelectorAll('.js-delete-trigger').forEach((boton) => {
        boton.addEventListener('click', () => {
            const form = boton.closest('form');
            if (!form || !dialog || !dialogMessage) {
                return;
            }
            const descripcion = form.getAttribute('data-descripcion') || 'este registro';
            formularioPendiente = form;
            dialogMessage.textContent = '¿Seguro que deseas eliminar "' + descripcion + '"?';
            dialog.showModal();
        });
    });

    if (cancelBtn && dialog) {
        cancelBtn.addEventListener('click', cerrarDialogConfirmacion);
    }
    registrarCierrePorBackdrop(dialog, cerrarDialogConfirmacion);

    if (confirmBtn && dialog) {
        confirmBtn.addEventListener('click', () => {
            if (formularioPendiente) {
                const form = formularioPendiente;
                formularioPendiente = null;
                dialog.close();
                form.submit();
            }
        });
    }

    // 8b. Total calculado en vivo para compras MSI (pago mensual × mensualidades)
    const formatoMxn = new Intl.NumberFormat('es-MX', { style: 'currency', currency: 'MXN' });
    const inputsMensualidad = document.querySelectorAll('.js-msi-mensualidad');
    const actualizarHintsTotalMsi = () => {
        inputsMensualidad.forEach((input) => {
            const plazo = document.getElementById(input.getAttribute('data-msi-plazo-input') || '');
            const hint = document.getElementById(input.getAttribute('data-msi-total-hint') || '');
            if (!plazo || !hint) {
                return;
            }
            const mensualidad = parseFloat(input.value);
            const meses = parseInt(plazo.value, 10);
            if (mensualidad > 0 && meses > 0) {
                const total = Math.round(mensualidad * meses * 100) / 100;
                hint.textContent =
                    'Total de la compra: ' +
                    formatoMxn.format(total) +
                    ' (' +
                    meses +
                    ' × ' +
                    formatoMxn.format(mensualidad) +
                    ')';
            } else {
                hint.textContent = 'Lo que te cobran cada mes.';
            }
        });
    };
    inputsMensualidad.forEach((input) => {
        input.addEventListener('input', actualizarHintsTotalMsi);
        const plazo = document.getElementById(input.getAttribute('data-msi-plazo-input') || '');
        if (plazo) {
            plazo.addEventListener('input', actualizarHintsTotalMsi);
        }
    });
    actualizarHintsTotalMsi();

    // 9. Modal de edición de compra a MSI
    const editMsiDialog = document.getElementById('edit-msi-dialog');
    const editMsiForm = document.getElementById('edit-msi-form');
    const editMsiClose = document.getElementById('edit-msi-close');
    const editMsiCancel = document.getElementById('edit-msi-cancel');

    if (editMsiDialog && editMsiForm) {
        const cerrarEditMsi = () => editMsiDialog.close();

        document.querySelectorAll('.js-msi-edit-trigger').forEach((boton) => {
            boton.addEventListener('click', () => {
                const action = boton.getAttribute('data-action') || '';
                if (!action.startsWith('/recurrentes/msi/')) {
                    return;
                }
                editMsiForm.setAttribute('action', action);

                const setVal = (id, attr) => {
                    const el = document.getElementById(id);
                    if (el) {
                        el.value = boton.getAttribute(attr) || '';
                    }
                };

                setVal('edit-msi-desc', 'data-descripcion');
                setVal('edit-msi-mensualidad', 'data-monto-mensualidad');
                setVal('edit-msi-plazo', 'data-numero-mensualidades');
                setVal('edit-msi-pagadas', 'data-mensualidades-pagadas');
                setVal('edit-msi-fecha', 'data-fecha-ultimo-pago');
                setVal('edit-msi-cuenta', 'data-cuenta-id');
                setVal('edit-msi-categoria', 'data-categoria-id');
                actualizarHintsTotalMsi();

                editMsiDialog.showModal();
            });
        });

        if (editMsiClose) {
            editMsiClose.addEventListener('click', cerrarEditMsi);
        }
        if (editMsiCancel) {
            editMsiCancel.addEventListener('click', cerrarEditMsi);
        }
        registrarCierrePorBackdrop(editMsiDialog, cerrarEditMsi);
    }

    // 9b. Modal de edición de próximo pago programado (/plan)
    const editPagoDialog = document.getElementById('edit-pago-dialog');
    const editPagoForm = document.getElementById('edit-pago-form');
    const editPagoClose = document.getElementById('edit-pago-close');
    const editPagoCancel = document.getElementById('edit-pago-cancel');

    if (editPagoDialog && editPagoForm) {
        const cerrarEditPago = () => editPagoDialog.close();

        document.querySelectorAll('.js-pago-edit-trigger').forEach((boton) => {
            boton.addEventListener('click', () => {
                const action = boton.getAttribute('data-action') || '';
                if (!action.startsWith('/plan/pagos/')) {
                    return;
                }
                editPagoForm.setAttribute('action', action);

                const setVal = (id, attr) => {
                    const el = document.getElementById(id);
                    if (el) {
                        el.value = boton.getAttribute(attr) || '';
                    }
                };

                setVal('edit-pago-desc', 'data-descripcion');
                setVal('edit-pago-monto', 'data-monto');
                setVal('edit-pago-fecha', 'data-fecha');
                setVal('edit-pago-cuenta', 'data-cuenta-id');
                setVal('edit-pago-categoria', 'data-categoria-id');

                editPagoDialog.showModal();
            });
        });

        if (editPagoClose) {
            editPagoClose.addEventListener('click', cerrarEditPago);
        }
        if (editPagoCancel) {
            editPagoCancel.addEventListener('click', cerrarEditPago);
        }
    }

    // 10. Filtro rápido y búsqueda en tarjetas MSI
    const msiSearchInput = document.getElementById('msi-search-input');
    const msiFilterBtns = document.querySelectorAll('.js-msi-filter-btn');
    const msiCards = document.querySelectorAll('#msi-cards-list .msi-card');
    const msiEmptyFilter = document.getElementById('msi-empty-filter');

    if (msiCards.length > 0 && (msiSearchInput || msiFilterBtns.length > 0)) {
        let filtroEstado = 'todas';

        const aplicarFiltrosMsi = () => {
            const termino = (msiSearchInput ? msiSearchInput.value : '').trim().toLowerCase();
            let visibles = 0;

            msiCards.forEach((card) => {
                const estado = card.getAttribute('data-msi-estado') || '';
                const texto = (card.getAttribute('data-msi-texto') || '').toLowerCase();

                const coincideEstado =
                    filtroEstado === 'todas' ||
                    (filtroEstado === 'activas' && estado === 'activa') ||
                    (filtroEstado === 'liquidadas' && estado === 'liquidada');
                const coincideTexto = !termino || texto.includes(termino);
                const mostrar = coincideEstado && coincideTexto;

                card.classList.toggle('hidden', !mostrar);
                if (mostrar) {
                    visibles++;
                }
            });

            if (msiEmptyFilter) {
                msiEmptyFilter.classList.toggle('hidden', visibles > 0);
            }
        };

        if (msiSearchInput) {
            msiSearchInput.addEventListener('input', aplicarFiltrosMsi);
        }

        msiFilterBtns.forEach((btn) => {
            btn.addEventListener('click', () => {
                filtroEstado = btn.getAttribute('data-msi-filter') || 'todas';
                msiFilterBtns.forEach((b) => b.classList.toggle('active', b === btn));
                aplicarFiltrosMsi();
            });
        });
    }

    // 11. Cálculo automático de fecha de pago para Tarjetas de Crédito
    const diasEnMes = (anio, mes1a12) => new Date(anio, mes1a12, 0).getDate();
    const pad2 = (n) => String(n).padStart(2, '0');
    const calcularFechaPagoTarjetaIso = (fechaIso, diaCorte, diaPago) => {
        if (!fechaIso || !diaCorte || !diaPago) {
            return null;
        }
        const partes = fechaIso.split('-').map((x) => parseInt(x, 10));
        if (partes.length !== 3 || partes.some(Number.isNaN)) {
            return null;
        }
        let anioCorte = partes[0];
        let mesCorte = partes[1];
        const diaRef = partes[2];
        const diaCorteMesRef = Math.min(diaCorte, diasEnMes(anioCorte, mesCorte));
        if (diaRef > diaCorteMesRef) {
            mesCorte += 1;
            if (mesCorte > 12) {
                mesCorte = 1;
                anioCorte += 1;
            }
        }
        let anioPago = anioCorte;
        let mesPago = diaPago > diaCorte ? mesCorte : mesCorte + 1;
        if (mesPago > 12) {
            mesPago = 1;
            anioPago += 1;
        }
        const diaPagoReal = Math.min(diaPago, diasEnMes(anioPago, mesPago));
        return `${anioPago}-${pad2(mesPago)}-${pad2(diaPagoReal)}`;
    };
    const formatearIsoMx = (iso) => {
        const [a, m, d] = iso.split('-');
        return `${d}/${m}/${a}`;
    };

    const cuentaMovSelect = document.getElementById('cuentaId');
    const fechaMovInput = document.getElementById('fecha');
    const labelFechaMov = document.getElementById('label-fecha');
    const hintTarjetaMov = document.getElementById('fecha-pago-tarjeta-hint');

    if (cuentaMovSelect && fechaMovInput && hintTarjetaMov) {
        const actualizarAvisoTarjetaMov = () => {
            const opt = cuentaMovSelect.options[cuentaMovSelect.selectedIndex];
            const tipoMov = tipoInput ? tipoInput.value : 'GASTO';
            const tipoCuenta = opt ? opt.getAttribute('data-tipo') : '';
            const diaCorte = opt ? parseInt(opt.getAttribute('data-dia-corte') || '', 10) : NaN;
            const diaPago = opt ? parseInt(opt.getAttribute('data-dia-pago') || '', 10) : NaN;

            if (
                tipoMov === 'GASTO' &&
                tipoCuenta === 'CREDITO' &&
                !Number.isNaN(diaCorte) &&
                !Number.isNaN(diaPago)
            ) {
                const fechaPagoIso = calcularFechaPagoTarjetaIso(
                    fechaMovInput.value,
                    diaCorte,
                    diaPago
                );
                if (labelFechaMov) {
                    labelFechaMov.textContent = 'Fecha de compra';
                }
                if (fechaPagoIso) {
                    hintTarjetaMov.textContent =
                        'Se irá en automático a la fecha de pago de tu tarjeta: ' +
                        formatearIsoMx(fechaPagoIso) +
                        ' (corte día ' +
                        diaCorte +
                        ', pago día ' +
                        diaPago +
                        ').';
                    hintTarjetaMov.classList.remove('hidden');
                    return;
                }
            }
            if (labelFechaMov) {
                labelFechaMov.textContent = 'Fecha';
            }
            hintTarjetaMov.classList.add('hidden');
        };

        cuentaMovSelect.addEventListener('change', actualizarAvisoTarjetaMov);
        fechaMovInput.addEventListener('change', actualizarAvisoTarjetaMov);
        if (tipoInput) {
            tipoInput.addEventListener('change', actualizarAvisoTarjetaMov);
            tipoButtons.forEach((btn) => btn.addEventListener('click', actualizarAvisoTarjetaMov));
        }
        actualizarAvisoTarjetaMov();
    }

    const pagoCuentaSelect = document.getElementById('pago-cuenta');
    const pagoFechaInput = document.getElementById('pago-fecha');
    const pagoTarjetaHint = document.getElementById('pago-fecha-tarjeta-hint');

    if (pagoCuentaSelect && pagoFechaInput) {
        const ajustarFechaPagoPlan = () => {
            const opt = pagoCuentaSelect.options[pagoCuentaSelect.selectedIndex];
            const tipoCuenta = opt ? opt.getAttribute('data-tipo') : '';
            const diaCorte = opt ? parseInt(opt.getAttribute('data-dia-corte') || '', 10) : NaN;
            const diaPago = opt ? parseInt(opt.getAttribute('data-dia-pago') || '', 10) : NaN;

            if (tipoCuenta === 'CREDITO' && !Number.isNaN(diaCorte) && !Number.isNaN(diaPago)) {
                const hoyIso = new Date().toISOString().slice(0, 10);
                const fechaPagoIso = calcularFechaPagoTarjetaIso(hoyIso, diaCorte, diaPago);
                if (fechaPagoIso) {
                    pagoFechaInput.value = fechaPagoIso;
                    if (pagoTarjetaHint) {
                        pagoTarjetaHint.textContent =
                            'Ajustada en automático a la fecha de pago de tu tarjeta (' +
                            formatearIsoMx(fechaPagoIso) +
                            ').';
                        pagoTarjetaHint.classList.remove('hidden');
                    }
                    return;
                }
            }
            if (pagoTarjetaHint) {
                pagoTarjetaHint.classList.add('hidden');
            }
        };

        pagoCuentaSelect.addEventListener('change', ajustarFechaPagoPlan);
    }
});
