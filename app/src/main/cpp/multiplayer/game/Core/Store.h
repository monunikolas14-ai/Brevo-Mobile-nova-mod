/*
    Plugin-SDK file
    Authors: GTA Community. See more here
    https://github.com/DK22Pac/plugin-sdk
    Do not delete this comment block. Respect others' work!
*/
#pragma once

template <typename ObjectType, size_t Capacity> class CStore {
public:
    size_t     m_nCount;
    ObjectType m_aObjects[Capacity];

public:
    CStore() {
        m_nCount = 0;
    }

    ObjectType& GetItemAtIndex(size_t index) {
        return m_aObjects[index];
    }

    // ENDLESS FIX: no bounds check before - one model too many (e.g. new skins in peds.ide) wrote past the
    // array into the next store and corrupted memory (invisible skins / objects, random crashes).
    // When the store is full the last slot is reused and the overflow is counted, so nothing outside is touched.
    inline ObjectType& AddItem() {
        if (m_nCount >= Capacity) {
            ++m_nOverflow;
            return m_aObjects[Capacity - 1];
        }
        auto& obj = m_aObjects[m_nCount];
        ++m_nCount;
        return obj;
    }

    [[nodiscard]] bool IsFull() const { return m_nCount >= Capacity; }
    [[nodiscard]] size_t GetOverflow() const { return m_nOverflow; }

private:
    size_t m_nOverflow = 0;   // after m_aObjects: the game only reads m_nCount + m_aObjects
};
