package com.company.pm.system.service.impl;

import com.company.pm.common.seq.SeqService;
import com.company.pm.system.entity.SysSeq;
import com.company.pm.system.mapper.SysSeqMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

@Service
public class SeqServiceImpl implements SeqService {

    private final SysSeqMapper mapper;

    public SeqServiceImpl(SysSeqMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public long next(String key, LocalDate date) {
        SysSeq seq = mapper.selectForUpdate(key);
        if (seq == null) {
            SysSeq created = new SysSeq();
            created.setSeqKey(key);
            created.setSeqDate(date);
            created.setCurVal(1L);
            try {
                mapper.insert(created);
                return 1L;
            } catch (DuplicateKeyException e) {
                // 并发首次取号，退回行锁路径
                seq = mapper.selectForUpdate(key);
                if (seq == null) {
                    throw e;
                }
            }
        }
        if (!date.equals(seq.getSeqDate())) {
            seq.setSeqDate(date);
            seq.setCurVal(1L);
        } else {
            seq.setCurVal(seq.getCurVal() + 1);
        }
        mapper.updateById(seq);
        return seq.getCurVal();
    }
}
