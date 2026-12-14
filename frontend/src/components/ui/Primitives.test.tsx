import { describe, expect, it, vi } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { Button } from './Button';
import { Modal } from './Modal';

describe('UI Primitives', () => {
  it('renders Button and prevents clicks when disabled or loading', async () => {
    const user = userEvent.setup();
    const onClick = vi.fn();
    const { rerender } = render(
      <Button onClick={onClick} isLoading>
        Submit
      </Button>,
    );

    const btn = screen.getByRole('button', { name: /submit/i });
    expect(btn).toBeDisabled();
    await user.click(btn);
    expect(onClick).not.toHaveBeenCalled();

    rerender(<Button onClick={onClick}>Submit</Button>);
    await user.click(screen.getByRole('button', { name: /submit/i }));
    expect(onClick).toHaveBeenCalledOnce();
  });

  it('closes Modal on Escape key or close button click', async () => {
    const user = userEvent.setup();
    const onClose = vi.fn();

    render(
      <Modal open onClose={onClose} title="Confirm Tickets">
        <p>Body</p>
      </Modal>,
    );

    expect(screen.getByRole('dialog', { name: /confirm tickets/i })).toBeInTheDocument();
    await user.keyboard('{Escape}');
    expect(onClose).toHaveBeenCalledTimes(1);

    await user.click(screen.getByRole('button', { name: /close modal/i }));
    expect(onClose).toHaveBeenCalledTimes(2);
  });

  it('traps keyboard Tab focus inside open modal and restores focus on close', async () => {
    const user = userEvent.setup();

    function ModalHarness() {
      const [open, setOpen] = useState(false);
      return (
        <div>
          <button type="button" onClick={() => setOpen(true)}>
            Open Dialog
          </button>
          <Modal open={open} onClose={() => setOpen(false)} title="Trap Test">
            <input aria-label="First field" />
            <button type="button" onClick={() => setOpen(false)}>
              Confirm Action
            </button>
          </Modal>
        </div>
      );
    }

    render(<ModalHarness />);
    const trigger = screen.getByRole('button', { name: /open dialog/i });
    await user.click(trigger);

    const firstField = screen.getByLabelText('First field');
    await waitFor(() => expect(firstField).toHaveFocus());

    await user.tab();
    expect(screen.getByRole('button', { name: /confirm action/i })).toHaveFocus();

    await user.tab();
    expect(screen.getByRole('button', { name: /close modal/i })).toHaveFocus();

    await user.tab();
    expect(firstField).toHaveFocus();

    await user.keyboard('{Escape}');
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(trigger).toHaveFocus();
  });
});
