import React, { useEffect, useState } from 'react';
import { X, RefreshCw, Terminal, Loader2, PlayCircle, StopCircle } from 'lucide-react';
import { fetchRuntimeLogs } from '../api';

interface RuntimeLogsModalProps {
  appId: number;
  appName: string;
  onClose: () => void;
}

export const RuntimeLogsModal: React.FC<RuntimeLogsModalProps> = ({ appId, appName, onClose }) => {
  const [logs, setLogs] = useState<string>('');
  const [containerId, setContainerId] = useState<string | null>(null);
  const [running, setRunning] = useState<boolean>(false);
  const [loading, setLoading] = useState<boolean>(true);
  const [tail, setTail] = useState<number>(200);
  const [autoRefresh, setAutoRefresh] = useState<boolean>(false);
  const [error, setError] = useState<string | null>(null);

  const loadLogs = async () => {
    setError(null);
    try {
      const data = await fetchRuntimeLogs(appId, tail);
      setLogs(data.logs);
      setContainerId(data.containerId);
      setRunning(data.running);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to fetch container logs');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadLogs();
  }, [appId, tail]);

  useEffect(() => {
    if (!autoRefresh) return;
    const interval = setInterval(loadLogs, 3000);
    return () => clearInterval(interval);
  }, [autoRefresh, appId, tail]);

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-950/80 backdrop-blur-sm animate-in fade-in duration-150">
      <div className="bg-slate-900 border border-slate-700/80 rounded-2xl w-full max-w-3xl shadow-2xl flex flex-col h-[80vh] overflow-hidden">
        <div className="px-6 py-4 border-b border-slate-800 flex items-center justify-between bg-slate-900/60">
          <div className="flex items-center space-x-3">
            <Terminal className="h-5 w-5 text-emerald-400" />
            <div>
              <div className="flex items-center space-x-2">
                <h3 className="font-semibold text-white tracking-wide">Runtime Container Logs</h3>
                {containerId && (
                  <span className={`inline-flex items-center px-2 py-0.5 rounded text-[10px] font-medium ${
                    running ? 'bg-emerald-500/10 text-emerald-400 border border-emerald-500/20' : 'bg-slate-800 text-slate-400'
                  }`}>
                    {running ? <PlayCircle className="h-3 w-3 mr-1" /> : <StopCircle className="h-3 w-3 mr-1" />}
                    {containerId.slice(0, 12)}
                  </span>
                )}
              </div>
              <p className="text-xs text-slate-400 font-mono">{appName}</p>
            </div>
          </div>

          <div className="flex items-center space-x-2">
            <select
              value={tail}
              onChange={(e) => setTail(Number(e.target.value))}
              className="bg-slate-950 border border-slate-700/80 rounded px-2 py-1 text-xs text-slate-300 focus:outline-none"
            >
              <option value={100}>100 lines</option>
              <option value={200}>200 lines</option>
              <option value={500}>500 lines</option>
              <option value={1000}>1000 lines</option>
            </select>

            <button
              onClick={() => setAutoRefresh((prev) => !prev)}
              className={`px-2.5 py-1 rounded text-xs border font-medium transition ${
                autoRefresh
                  ? 'bg-emerald-500/10 text-emerald-400 border-emerald-500/30'
                  : 'bg-slate-800 text-slate-400 border-slate-700 hover:text-white'
              }`}
            >
              Auto-refresh (3s)
            </button>

            <button
              onClick={loadLogs}
              disabled={loading}
              className="p-1.5 text-slate-400 hover:text-white rounded-lg hover:bg-slate-800 transition"
              title="Refresh logs"
            >
              <RefreshCw className={`h-4 w-4 ${loading ? 'animate-spin' : ''}`} />
            </button>

            <button
              onClick={onClose}
              className="text-slate-400 hover:text-white p-1 rounded-lg hover:bg-slate-800 transition"
            >
              <X className="h-5 w-5" />
            </button>
          </div>
        </div>

        <div className="flex-1 bg-slate-950 p-4 font-mono text-xs overflow-y-auto text-slate-300 select-text leading-relaxed">
          {error && (
            <div className="text-rose-400 p-2 bg-rose-500/10 border border-rose-500/20 rounded mb-2">
              {error}
            </div>
          )}

          {loading && !logs ? (
            <div className="flex items-center justify-center h-full text-slate-500 space-x-2">
              <Loader2 className="h-5 w-5 animate-spin text-cyan-400" />
              <span>Fetching container logs...</span>
            </div>
          ) : !logs ? (
            <div className="flex items-center justify-center h-full text-slate-600">
              No runtime log output received from container yet.
            </div>
          ) : (
            <pre className="whitespace-pre-wrap break-all">{logs}</pre>
          )}
        </div>
      </div>
    </div>
  );
};
