// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import App from './App';
afterEach(() => { cleanup(); vi.unstubAllGlobals(); });

describe('sign-in screen', () => {
  it('shows the demo sign-in and account creation form', () => {
    render(<App />);
    expect(screen.getByText('Sign in / Create account')).toBeTruthy();
    expect(screen.getByDisplayValue('demo@taskflow.local')).toBeTruthy();
  });

  it('creates a manual task and approves an AI suggestion', async () => {
    let tasks: any[] = [];
    let suggestion: any = { id: 's-1', title: 'Review the proposal', description: 'Read and comment', priority: 'MEDIUM', state: 'PENDING', possible_duplicate: false };
    vi.stubGlobal('fetch', vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = new URL(String(input), window.location.origin).pathname;
      const method = (init?.method || 'GET').toUpperCase();
      const respond = (body: any, status = 200) => Promise.resolve({ ok: status < 400, status, json: () => Promise.resolve(body) });
      if (url.endsWith('/auth/me')) return respond({}, 401);
      if (url.endsWith('/auth/csrf')) return respond({ token: 'csrf-test' });
      if (url.endsWith('/auth/login')) return respond({ id: 'u-1', email: 'demo@taskflow.local' });
      if (url.endsWith('/auth/register')) return respond({}, 409);
      if (url.endsWith('/integrations/gmail/status')) return respond({ mode: 'DEMO', connected: false });
      if (url.endsWith('/tasks') && method === 'POST') {
        tasks.push({ id: 't-1', title: JSON.parse(String(init?.body)).title, status: 'TODO', priority: 'MEDIUM', source: 'MANUAL' });
        return respond(tasks[0]);
      }
      if (url.endsWith('/tasks')) return respond(tasks);
      if (url.endsWith('/suggestions') && method === 'GET') return respond([suggestion]);
      if (url.endsWith('/s-1/approve')) {
        suggestion = { ...suggestion, state: 'APPROVED' };
        tasks.push({ id: 't-2', title: suggestion.title, status: 'TODO', priority: suggestion.priority, source: 'GMAIL_AI' });
        return respond(tasks[1]);
      }
      return respond({}, 204);
    }));

    render(<App />);
    fireEvent.click(screen.getByText('Sign in / Create account'));
    await screen.findByText('Good morning');
    fireEvent.change(screen.getByPlaceholderText('Add a task to your list…'), { target: { value: 'Write project notes' } });
    fireEvent.click(screen.getByText('Add task'));
    await screen.findByText('Write project notes');
    fireEvent.click(screen.getByText(/AI suggestions/));
    await screen.findByText('Review the proposal');
    fireEvent.click(screen.getByText('Add task'));
    fireEvent.click(screen.getByText('My tasks'));
    await waitFor(() => expect(screen.getByText('Review the proposal')).toBeTruthy());
  });
});
