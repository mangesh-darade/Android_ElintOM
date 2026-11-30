package com.elintpos.wrapper.bridge

/**
 * JavaScript that turns what the user is printing into the HTML the printer draws.
 *
 * It runs at the moment window.print() is called (see MainActivity's print override),
 * because some pages swap their own body for the printable part, call print() and
 * restore the page straight after (Omnichannel's ooPrintDiv). Reading the page later
 * would see the whole screen, not the receipt.
 */
object PrintHtmlExtractor {
    /** A JS function expression: `(FUNCTION)()` returns the HTML, or '' on failure. */
    const val FUNCTION = """
function() {
                            try {
                                if (typeof window.elintposInvoiceHtml === 'function') {
                                    var customHtml = window.elintposInvoiceHtml();
                                    if (customHtml && customHtml.trim().length > 0) {
                                        return customHtml;
                                    }
                                }
                                // Print the modal whose Print button was pressed (the top one when
                                // modals are stacked, e.g. View Payments over Recent POS Sale),
                                // not the first #receiptData on the page.
                                var shown = function(m) {
                                    var s = window.getComputedStyle(m);
                                    return s.display !== 'none' && s.visibility !== 'hidden';
                                };
                                var modals = Array.prototype.filter.call(document.querySelectorAll('.modal'), shown);
                                var modal = null;
                                var active = document.activeElement;
                                if (active && active.closest) {
                                    var owner = active.closest('.modal');
                                    if (owner && shown(owner)) modal = owner;
                                }
                                if (!modal && modals.length) {
                                    modal = modals[0];
                                    for (var m = 1; m < modals.length; m++) {
                                        var z = parseInt(window.getComputedStyle(modals[m]).zIndex, 10) || 0;
                                        var top = parseInt(window.getComputedStyle(modal).zIndex, 10) || 0;
                                        if (z >= top) modal = modals[m];
                                    }
                                }
                                var receipt = null;
                                var wrapModal = false;
                                if (modal) {
                                    receipt = modal.querySelector('#receiptData, #receipt-data');
                                    if (!receipt) {
                                        receipt = modal.querySelector('.modal-content') || modal;
                                        wrapModal = true;
                                    } else if (receipt.querySelector('table thead th') && !receipt.querySelector('#order-table, .order-table, .print-table, table.stable')) {
                                        // Eshop View Payments sits inside #receiptData. Five columns
                                        // on a roll split the last words. Print it as label/value lines.
                                        wrapModal = true;
                                    }
                                }
                                receipt = receipt || document.getElementById('receiptData') || document.getElementById('receipt-data') || document.getElementById('wrapper') || document.body;
                                var clone = receipt.cloneNode(true);
                                if (wrapModal) {
                                    // Tag each cell with its column name so the printer can draw
                                    // every row as "Label   value" lines on narrow paper.
                                    var tables = clone.querySelectorAll('table');
                                    for (var t = 0; t < tables.length; t++) {
                                        var heads = tables[t].querySelectorAll('thead th');
                                        var rows = tables[t].querySelectorAll('tbody tr');
                                        for (var r = 0; r < rows.length; r++) {
                                            var cells = rows[r].children;
                                            for (var c = 0; c < cells.length && c < heads.length; c++) {
                                                cells[c].setAttribute('data-label', (heads[c].textContent || '').trim());
                                            }
                                        }
                                    }
                                    var box = document.createElement('div');
                                    box.className = 'elint-modal-print';
                                    box.appendChild(clone);
                                    clone = box;
                                }
                                var noPrints = clone.querySelectorAll('.no-print, .alert, button, .btn, #buttons');
                                for (var i = 0; i < noPrints.length; i++) {
                                    noPrints[i].parentNode.removeChild(noPrints[i]);
                                }
                                var headContent = document.head ? document.head.innerHTML : '';
                                var fullHtml = '<!DOCTYPE html><html><head>' + headContent + '</head><body>' + clone.outerHTML + '</body></html>';
                                return fullHtml;
                            } catch (e) {
                                return '';
                            }
}
"""
}
