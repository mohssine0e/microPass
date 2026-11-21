import React, { useEffect, useState } from 'react';
import { X, Plus, Trash2, Lock, Eye, EyeOff, Save, Loader2, Key } from 'lucide-react';
import { EnvironmentVariable } from '../types';
import { fetchAppEnv, saveAppEnv } from '../api';

interface EnvironmentModalProps {
  appId: number;
  appName: string;
  onClose: () => void;
}

export const EnvironmentModal: React.FC<EnvironmentModalProps> = ({ appId, appName, onClose }) => {
  const [vars, setVars] = useState<EnvironmentVariable[]>([]);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);
  const [revealed, setRevealed] = useState<Record<number, boolean>>({});

  useEffect(() => {
    loadEnv();
  }, [appId]);

  const loadEnv = async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await fetchAppEnv(appId);
      setVars(data);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load variables');
    } finally {
      setLoading(false);
    }
  };

  const handleAdd = () => {
    setVars((prev) => [...prev, { key: '', value: '', isSecret: false }]);
  };

  const handleRemove = (index: number) => {
    setVars((prev) => prev.filter((_, i) => i !== index));
  };

  const handleChange = (index: number, field: keyof EnvironmentVariable, value: any) => {
    setVars((prev) => {
      const next = [...prev];
      next[index] = { ...next[index], [field]: value };
      return next;
    });
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setSuccess(null);

    // Validate keys
    for (const v of vars) {
      if (!v.key.trim()) {
        setError('Variable names cannot be empty.');
        return;
      }
      if (!/^[A-Za-z_][A-Za-z0-9_]*$/.test(v.key.trim())) {
        setError(`Invalid variable name "${v.key}". Must be alphanumeric and start with a letter/underscore.`);
        return;
      }
    }

    setSaving(true);
    try {
      const updated = await saveAppEnv(appId, vars);
      setVars(updated);
      setSuccess('Environment variables saved! Redeploy to apply changes to container.');
      setTimeout(() => setSuccess(null), 4000);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to save variables');
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-950/80 backdrop-blur-sm animate-in fade-in duration-150">
      <div className="bg-slate-900 border border-slate-700/80 rounded-2xl w-full max-w-2xl shadow-2xl flex flex-col max-h-[85vh] overflow-hidden">
        <div className="px-6 py-4 border-b border-slate-800 flex items-center justify-between bg-slate-900/60">
          <div className="flex items-center space-x-2.5">
            <Key className="h-5 w-5 text-amber-400" />
            <div>
              <h3 className="font-semibold text-white tracking-wide">Environment Variables</h3>
              <p className="text-xs text-slate-400 font-mono">{appName}</p>
            </div>
          </div>
          <button
            onClick={onClose}
            className="text-slate-400 hover:text-white p-1 rounded-lg hover:bg-slate-800 transition"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        <form onSubmit={handleSave} className="flex-1 overflow-y-auto p-6 space-y-4">
          {error && (
            <div className="p-3 rounded-lg bg-rose-500/10 border border-rose-500/20 text-rose-400 text-xs">
              {error}
            </div>
          )}

          {success && (
            <div className="p-3 rounded-lg bg-emerald-500/10 border border-emerald-500/20 text-emerald-400 text-xs">
              {success}
            </div>
          )}

          <div className="text-xs text-slate-400 mb-2">
            Configure runtime environment variables injected into the container (`docker run -e`). Secret values are masked in the UI.
          </div>

          {loading ? (
            <div className="flex items-center justify-center py-12 text-slate-400 space-x-2 text-sm">
              <Loader2 className="h-5 w-5 animate-spin text-cyan-400" />
              <span>Loading configuration...</span>
            </div>
          ) : (
            <div className="space-y-3">
              {vars.length === 0 ? (
                <div className="border border-dashed border-slate-800 rounded-xl p-8 text-center text-slate-500 text-sm">
                  No environment variables defined yet.
                </div>
              ) : (
                vars.map((v, idx) => (
                  <div key={idx} className="flex items-center space-x-2 bg-slate-950/60 p-2.5 rounded-lg border border-slate-800">
                    <input
                      type="text"
                      placeholder="KEY (e.g. DATABASE_URL)"
                      value={v.key}
                      onChange={(e) => handleChange(idx, 'key', e.target.value.toUpperCase())}
                      className="w-1/3 bg-slate-900 border border-slate-700/80 rounded px-2.5 py-1.5 text-xs text-slate-100 font-mono focus:outline-none focus:border-amber-400"
                    />
                    <div className="relative flex-1">
                      <input
                        type={v.isSecret && !revealed[idx] ? 'password' : 'text'}
                        placeholder={v.isSecret ? 'Secret value (masked)' : 'Value'}
                        value={v.value}
                        onChange={(e) => handleChange(idx, 'value', e.target.value)}
                        className="w-full bg-slate-900 border border-slate-700/80 rounded px-2.5 py-1.5 text-xs text-slate-100 font-mono focus:outline-none focus:border-amber-400 pr-8"
                      />
                      {v.isSecret && (
                        <button
                          type="button"
                          onClick={() => setRevealed((prev) => ({ ...prev, [idx]: !prev[idx] }))}
                          className="absolute right-2 top-2 text-slate-400 hover:text-slate-200"
                        >
                          {revealed[idx] ? <EyeOff className="h-3.5 w-3.5" /> : <Eye className="h-3.5 w-3.5" />}
                        </button>
                      )}
                    </div>
                    <button
                      type="button"
                      onClick={() => handleChange(idx, 'isSecret', !v.isSecret)}
                      title={v.isSecret ? 'Marked as Secret (Masked)' : 'Mark as Secret'}
                      className={`p-1.5 rounded transition ${
                        v.isSecret ? 'text-amber-400 bg-amber-500/10' : 'text-slate-500 hover:text-slate-300'
                      }`}
                    >
                      <Lock className="h-4 w-4" />
                    </button>
                    <button
                      type="button"
                      onClick={() => handleRemove(idx)}
                      className="text-slate-500 hover:text-rose-400 p-1.5 rounded transition"
                    >
                      <Trash2 className="h-4 w-4" />
                    </button>
                  </div>
                ))
              )}

              <button
                type="button"
                onClick={handleAdd}
                className="w-full py-2 border border-dashed border-slate-700/80 rounded-lg text-slate-400 hover:text-white hover:border-slate-500 text-xs flex items-center justify-center space-x-1.5 transition"
              >
                <Plus className="h-4 w-4" />
                <span>Add Environment Variable</span>
              </button>
            </div>
          )}

          <div className="pt-4 border-t border-slate-800 flex justify-end space-x-3">
            <button
              type="button"
              onClick={onClose}
              className="px-4 py-2 text-xs font-medium text-slate-400 hover:text-white transition"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={saving || loading}
              className="px-4 py-2 bg-amber-500 hover:bg-amber-400 text-slate-950 font-semibold text-xs rounded-lg flex items-center space-x-1.5 transition disabled:opacity-50"
            >
              {saving ? <Loader2 className="h-4 w-4 animate-spin" /> : <Save className="h-4 w-4" />}
              <span>Save Configuration</span>
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};
