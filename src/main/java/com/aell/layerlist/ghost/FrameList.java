package com.aell.layerlist.ghost;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.ListIterator;
import java.util.NoSuchElementException;
import java.util.Spliterator;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

/**
 * Список «что рисовать в этом кадре» для Litematica: сундуки, таблички, мобы схемы. С 0.29.2 (0.28.9, 0.26.17, 0.30) он
 * там — {@link CopyOnWriteArrayList}: каждое добавление копирует весь список. Наполняется он заново каждый кадр, поэтому
 * тысяча сундуков — это полмиллиона переписанных ссылок за кадр, пять тысяч — двенадцать миллионов. Здесь обычный
 * список под тем же типом: и наполняет, и читает его один поток рендера.
 *
 * <p>{@code null} не берём: так Litematica отмечает «рисовать нечего», а при рисовании такие всё равно пропускает.
 */
@Environment(EnvType.CLIENT)
public final class FrameList<E> extends CopyOnWriteArrayList<E>
{
    private final transient ArrayList<E> items = new ArrayList<>();

    @Override
    public boolean add(E item)
    {
        return item != null && this.items.add(item);
    }

    @Override
    public void add(int index, E item)
    {
        if (item != null)
        {
            this.items.add(index, item);
        }
    }

    @Override
    public boolean addAll(Collection<? extends E> more)
    {
        boolean changed = false;

        for (E item : more)
        {
            changed |= this.add(item);
        }

        return changed;
    }

    @Override
    public boolean addIfAbsent(E item)
    {
        return ! this.items.contains(item) && this.add(item);
    }

    @Override
    public void clear()
    {
        this.items.clear();
    }

    @Override
    public int size()
    {
        return this.items.size();
    }

    @Override
    public boolean isEmpty()
    {
        return this.items.isEmpty();
    }

    @Override
    public E get(int index)
    {
        return this.items.get(index);
    }

    @Override
    public E set(int index, E item)
    {
        return this.items.set(index, item);
    }

    @Override
    public E remove(int index)
    {
        return this.items.remove(index);
    }

    @Override
    public boolean remove(Object item)
    {
        return this.items.remove(item);
    }

    @Override
    public boolean removeIf(Predicate<? super E> filter)
    {
        return this.items.removeIf(filter);
    }

    @Override
    public boolean contains(Object item)
    {
        return this.items.contains(item);
    }

    @Override
    public int indexOf(Object item)
    {
        return this.items.indexOf(item);
    }

    /** По номерам, а не {@link ArrayList#iterator}: список, тронутый во время обхода, не должен ронять кадр. */
    @Override
    public Iterator<E> iterator()
    {
        return new Iterator<>()
        {
            private int next;

            @Override
            public boolean hasNext()
            {
                return this.next < FrameList.this.items.size();
            }

            @Override
            public E next()
            {
                if (! this.hasNext())
                {
                    throw new NoSuchElementException();
                }

                return FrameList.this.items.get(this.next++);
            }
        };
    }

    @Override
    public ListIterator<E> listIterator()
    {
        return new ArrayList<>(this.items).listIterator();
    }

    @Override
    public ListIterator<E> listIterator(int index)
    {
        return new ArrayList<>(this.items).listIterator(index);
    }

    @Override
    public Spliterator<E> spliterator()
    {
        return new ArrayList<>(this.items).spliterator();
    }

    @Override
    public void forEach(Consumer<? super E> action)
    {
        for (int i = 0; i < this.items.size(); ++i)
        {
            action.accept(this.items.get(i));
        }
    }

    @Override
    public Object[] toArray()
    {
        return this.items.toArray();
    }

    @Override
    public <T> T[] toArray(T[] into)
    {
        return this.items.toArray(into);
    }

    @Override
    public String toString()
    {
        return this.items.toString();
    }

    @Override
    public boolean equals(Object other)
    {
        return other == this;
    }

    @Override
    public int hashCode()
    {
        return System.identityHashCode(this);
    }
}
