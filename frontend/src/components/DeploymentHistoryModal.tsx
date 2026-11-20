import { useCallback, useEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { Clock3, Loader2, RefreshCw, Terminal, X } from 'lucide-react';
import { fetchDeploymentHistory } from '../api';
import { useDialogFocus } from '../dialogFocus';
import { getStatusLabel, getStatusTone } from '../status';
import type { Deployment } from '../types';

interface DeploymentHistoryModalProps {
  appId: number;
  appName: string;
  onClose: () => void;
  onOpenLogs: (deployment: Deployment) => void;
}

function formatTime(value?: string): string {
  return value ? new Date(value).toLocaleString() : 'Still running';
}

export function DeploymentHistoryModal({ appId, appName, onClose, onOpenLogs }: DeploymentHistoryModalProps) {
  const [deployments, setDeployments] = useState<Deployment[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const dialogRef = useRef<HTMLElement>(null);
  const closeButtonRef = useRef<HTMLButtonElement>(null);
  useDialogFocus(dialogRef, closeButtonRef);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      setDeployments(await fetchDeploymentHistory(appId));
      setError(null);
    } catch (caught: unknown) {
      setError(caught instanceof Error ? caught.message : 'Could not load deployment history');
    } finally {
      setLoading(false);
    }
  }, [appId]);

  useEffect(() => { void load(); }, [load]);

  useEffect(() => {
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => {
      document.body.style.overflow = previousOverflow;
      window.removeEventListener('keydown', handleKeyDown);
    };
  }, [onClose]);

  return createPortal(
    <div className="modal-backdrop console-backdrop" role="presentation">
      <section ref={dialogRef} className="modal-shell console-modal history-modal" role="dialog" aria-modal="true" aria-labelledby="history-title">
        <header className="console-header">
          <div className="console-title">
            <span className="console-title__mark"><Clock3 className="h-5 w-5" /></span>
            <div><span>Deployment history</span><h2 id="history-title">{appName}</h2></div>
          </div>
          <div className="console-header__actions">
            <button type="button" onClick={() => void load()} className="modal-icon-button" aria-label="Refresh history" disabled={loading}>
              <RefreshCw className={`h-4 w-4 ${loading ? 'animate-spin' : ''}`} />
            </button>
            <button ref={closeButtonRef} type="button" onClick={onClose} className="modal-icon-button" aria-label="Close history">
              <X className="h-4 w-4" />
            </button>
          </div>
        </header>

        <div className="history-content">
          {error && <div className="form-error" role="alert">{error}</div>}
          {loading && deployments.length === 0 ? (
            <div className="history-empty"><Loader2 className="h-5 w-5 animate-spin" />Loading deployments…</div>
          ) : deployments.length === 0 ? (
            <div className="history-empty">No deployments yet. Use Deploy now to create the first run.</div>
          ) : (
            <ol className="history-list">
              {deployments.map((deployment) => (
                <li key={deployment.id} className="history-row">
                  <div className="history-row__main">
                    <strong>Run #{deployment.id}</strong>
                    <span className={`status-pill status-pill--${getStatusTone(deployment.status)}`}>
                      <i />{getStatusLabel(deployment.status)}
                    </span>
                    <small>{formatTime(deployment.startedAt)}</small>
                  </div>
                  {deployment.recoveryMessage && <p className="history-row__recovery">{deployment.recoveryMessage}</p>}
                  <div className="history-row__details">
                    <span>Revision <code>{deployment.commitHash?.slice(0, 8) || '—'}</code></span>
                    <span>Finished <time>{formatTime(deployment.finishedAt)}</time></span>
                    <button type="button" onClick={() => onOpenLogs(deployment)} className="button button--secondary">
                      <Terminal className="h-4 w-4" /> View logs
                    </button>
                  </div>
                </li>
              ))}
            </ol>
          )}
        </div>
      </section>
    </div>,
    document.body,
  );
}
