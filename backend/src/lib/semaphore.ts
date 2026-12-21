/**
 * FIFO async semaphore. Permits are transferred directly from a releaser to
 * the next waiter, so there is no window where a third caller can slip past
 * the limit.
 */
export class Semaphore {
  private active = 0;
  private readonly waiting: Array<() => void> = [];

  constructor(private readonly permits: number) {
    if (permits < 1) throw new Error("Semaphore needs at least 1 permit");
  }

  async acquire(): Promise<() => void> {
    if (this.active < this.permits) {
      this.active += 1;
    } else {
      // The releaser transfers its permit to us before resolving.
      await new Promise<void>((resolve) => this.waiting.push(resolve));
    }

    let released = false;
    return () => {
      if (released) return;
      released = true;
      const next = this.waiting.shift();
      if (next) next();
      else this.active -= 1;
    };
  }
}
