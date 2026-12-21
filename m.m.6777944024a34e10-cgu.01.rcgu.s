	.def	@feat.00;
	.scl	3;
	.type	0;
	.endef
	.globl	@feat.00
@feat.00 = 0
	.intel_syntax noprefix
	.file	"m.6777944024a34e10-cgu.01"
	.def	_ZN5alloc11collections5btree4node115NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$16push_with_handle17hd514e0f5283fac4dE;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc11collections5btree4node115NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$16push_with_handle17hd514e0f5283fac4dE,unique,0
	.globl	_ZN5alloc11collections5btree4node115NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$16push_with_handle17hd514e0f5283fac4dE
	.p2align	4
_ZN5alloc11collections5btree4node115NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$16push_with_handle17hd514e0f5283fac4dE:
.seh_proc _ZN5alloc11collections5btree4node115NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$16push_with_handle17hd514e0f5283fac4dE
	sub	rsp, 40
	.seh_stackalloc 40
	.seh_endprologue
	mov	r10, qword ptr [rdx]
	movzx	eax, word ptr [r10 + 142]
	cmp	rax, 11
	jae	.LBB0_2
	lea	r11d, [rax + 1]
	mov	word ptr [r10 + 142], r11w
	mov	dword ptr [r10 + 4*rax + 96], r8d
	mov	qword ptr [r10 + 8*rax + 8], r9
	mov	rdx, qword ptr [rdx + 8]
	mov	qword ptr [rcx], r10
	mov	qword ptr [rcx + 8], rdx
	mov	qword ptr [rcx + 16], rax
	mov	rax, rcx
	.seh_startepilogue
	add	rsp, 40
	.seh_endepilogue
	ret
.LBB0_2:
	lea	rcx, [rip + anon.aad39224a8af322786f47808c843ac01.2.llvm.3608783730509214694]
	lea	r8, [rip + anon.aad39224a8af322786f47808c843ac01.4.llvm.3608783730509214694]
	mov	edx, 32
	call	_ZN4core9panicking5panic17hf15e34450baf3f00E
	int3
	.seh_endproc

	.def	_ZN5alloc11collections5btree4node117NodeRef$LT$alloc..collections..btree..node..marker..Owned$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$13from_new_leaf17h0e9f707555807789E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc11collections5btree4node117NodeRef$LT$alloc..collections..btree..node..marker..Owned$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$13from_new_leaf17h0e9f707555807789E,unique,1
	.globl	_ZN5alloc11collections5btree4node117NodeRef$LT$alloc..collections..btree..node..marker..Owned$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$13from_new_leaf17h0e9f707555807789E
	.p2align	4
_ZN5alloc11collections5btree4node117NodeRef$LT$alloc..collections..btree..node..marker..Owned$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$13from_new_leaf17h0e9f707555807789E:
	mov	rax, rcx
	xor	edx, edx
	ret

	.def	_ZN5alloc11collections5btree4node171Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$NodeType$GT$$C$alloc..collections..btree..node..marker..KV$GT$12into_val_mut17h3a21e3a9a305196aE;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc11collections5btree4node171Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$NodeType$GT$$C$alloc..collections..btree..node..marker..KV$GT$12into_val_mut17h3a21e3a9a305196aE,unique,2
	.globl	_ZN5alloc11collections5btree4node171Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$NodeType$GT$$C$alloc..collections..btree..node..marker..KV$GT$12into_val_mut17h3a21e3a9a305196aE
	.p2align	4
_ZN5alloc11collections5btree4node171Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$NodeType$GT$$C$alloc..collections..btree..node..marker..KV$GT$12into_val_mut17h3a21e3a9a305196aE:
	mov	rax, qword ptr [rcx]
	mov	rcx, qword ptr [rcx + 16]
	lea	rax, [rax + 8*rcx]
	add	rax, 8
	ret

	.def	_ZN5alloc11collections5btree4node171Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$NodeType$GT$$C$alloc..collections..btree..node..marker..KV$GT$6kv_mut17h4b8f4e7b030f9683E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc11collections5btree4node171Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$NodeType$GT$$C$alloc..collections..btree..node..marker..KV$GT$6kv_mut17h4b8f4e7b030f9683E,unique,3
	.globl	_ZN5alloc11collections5btree4node171Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$NodeType$GT$$C$alloc..collections..btree..node..marker..KV$GT$6kv_mut17h4b8f4e7b030f9683E
	.p2align	4
_ZN5alloc11collections5btree4node171Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$NodeType$GT$$C$alloc..collections..btree..node..marker..KV$GT$6kv_mut17h4b8f4e7b030f9683E:
	mov	rdx, qword ptr [rcx]
	mov	rcx, qword ptr [rcx + 16]
	lea	rax, [rdx + 4*rcx]
	add	rax, 96
	lea	rdx, [rdx + 8*rcx]
	add	rdx, 8
	ret

	.def	_ZN5alloc11collections5btree4node173Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Immut$C$K$C$V$C$NodeType$GT$$C$alloc..collections..btree..node..marker..KV$GT$7into_kv17h6134fb369d2ec495E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc11collections5btree4node173Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Immut$C$K$C$V$C$NodeType$GT$$C$alloc..collections..btree..node..marker..KV$GT$7into_kv17h6134fb369d2ec495E,unique,4
	.globl	_ZN5alloc11collections5btree4node173Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Immut$C$K$C$V$C$NodeType$GT$$C$alloc..collections..btree..node..marker..KV$GT$7into_kv17h6134fb369d2ec495E
	.p2align	4
_ZN5alloc11collections5btree4node173Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Immut$C$K$C$V$C$NodeType$GT$$C$alloc..collections..btree..node..marker..KV$GT$7into_kv17h6134fb369d2ec495E:
	mov	rdx, qword ptr [rcx]
	mov	rcx, qword ptr [rcx + 16]
	lea	rax, [rdx + 4*rcx]
	add	rax, 96
	lea	rdx, [rdx + 8*rcx]
	add	rdx, 8
	ret

	.def	_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E,unique,5
	.globl	_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E
	.p2align	4
_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E:
.Lfunc_begin0:
.seh_proc _ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E
	.seh_handler __CxxFrameHandler3, @unwind, @except
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 152
	.seh_stackalloc 152
	lea	rbp, [rsp + 128]
	.seh_setframe rbp, 128
	.seh_endprologue
	mov	qword ptr [rbp + 16], -2
	mov	r14, r9
	mov	r12, qword ptr [rdx]
	movzx	esi, word ptr [r12 + 142]
	cmp	rsi, 11
	jae	.LBB5_1
	mov	rbx, qword ptr [rdx + 16]
	lea	r15, [rbx + 1]
	lea	rax, [r12 + 4*rbx]
	add	rax, 96
	cmp	r15, rsi
	jbe	.LBB5_23
	mov	dword ptr [rax], r8d
	jmp	.LBB5_24
.LBB5_1:
	mov	r15, qword ptr [rdx + 16]
	cmp	r15, 5
	mov	qword ptr [rbp - 56], rcx
	mov	dword ptr [rbp - 24], r8d
	jae	.LBB5_5
	mov	qword ptr [rbp + 8], r15
	mov	r15d, 4
	xor	esi, esi
	jmp	.LBB5_10
.LBB5_23:
	mov	rdi, rcx
	lea	rcx, [r12 + 96]
	lea	rcx, [rcx + 4*r15]
	mov	qword ptr [rbp], r14
	mov	r14, rsi
	sub	r14, rbx
	mov	r13d, r8d
	lea	r8, [4*r14]
	mov	qword ptr [rbp - 16], rdx
	mov	rdx, rax
	call	memmove
	mov	dword ptr [r12 + 4*rbx + 96], r13d
	lea	rdx, [r12 + 8*rbx]
	add	rdx, 8
	lea	rcx, [r12 + 8*r15]
	add	rcx, 8
	shl	r14, 3
	mov	r8, r14
	mov	r14, qword ptr [rbp]
	call	memmove
	mov	rcx, rdi
	mov	rdx, qword ptr [rbp - 16]
.LBB5_24:
	inc	esi
	mov	qword ptr [r12 + 8*rbx + 8], r14
	mov	word ptr [r12 + 142], si
	mov	rax, qword ptr [rdx + 8]
	jmp	.LBB5_25
.LBB5_5:
	je	.LBB5_6
	cmp	r15, 6
	jne	.LBB5_8
	mov	r15d, 5
	mov	sil, 1
	mov	qword ptr [rbp + 8], 0
	jmp	.LBB5_10
.LBB5_6:
	xor	esi, esi
	mov	qword ptr [rbp + 8], r15
	jmp	.LBB5_10
.LBB5_8:
	add	r15, -7
	mov	qword ptr [rbp + 8], r15
	mov	r15d, 6
	mov	sil, 1
.LBB5_10:
	mov	r13, qword ptr [rdx + 8]
	call	_RNvCs1Y7DaGC1cwg_7___rustc35___rust_no_alloc_shim_is_unstable_v2
	mov	ecx, 144
	mov	edx, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc12___rust_alloc
	test	rax, rax
	je	.LBB5_78
	mov	rdi, rax
	mov	qword ptr [rbp], r14
	mov	qword ptr [rax], 0
	movzx	eax, word ptr [r12 + 142]
	mov	r14, r15
	not	r14
	add	r14, rax
	mov	word ptr [rdi + 142], r14w
	cmp	r14, 12
	jae	.LBB5_12
	mov	rbx, qword ptr [r12 + 8*r15 + 8]
	mov	eax, dword ptr [r12 + 4*r15 + 96]
	mov	dword ptr [rbp - 16], eax
	lea	rdx, [r12 + 4*r15]
	add	rdx, 100
	lea	rcx, [rdi + 96]
	lea	r8, [4*r14]
	call	memcpy
	lea	rdx, [r12 + 8*r15]
	add	rdx, 16
	lea	rcx, [rdi + 8]
	shl	r14, 3
	mov	r8, r14
	call	memcpy
	mov	word ptr [r12 + 142], r15w
	xor	eax, eax
	test	sil, sil
	mov	rcx, rdi
	cmove	rcx, r12
	cmove	rax, r13
	mov	qword ptr [rbp - 40], rax
	movzx	esi, word ptr [rcx + 142]
	movzx	r14d, si
	mov	rax, qword ptr [rbp + 8]
	lea	rdx, [rcx + 4*rax]
	add	rdx, 96
	cmp	r14, rax
	mov	qword ptr [rbp - 8], rcx
	mov	r15, rdi
	jbe	.LBB5_16
	lea	rax, [rcx + 96]
	mov	rcx, qword ptr [rbp + 8]
	lea	rcx, [rax + 4*rcx]
	add	rcx, 4
	sub	r14d, dword ptr [rbp + 8]
	lea	r8d, [4*r14]
	call	memmove
	mov	rax, qword ptr [rbp + 8]
	mov	rcx, qword ptr [rbp - 8]
	mov	edx, dword ptr [rbp - 24]
	mov	dword ptr [rcx + 4*rax + 96], edx
	mov	rax, qword ptr [rbp + 8]
	mov	rcx, qword ptr [rbp - 8]
	lea	rdx, [rcx + 8*rax + 8]
	mov	rax, qword ptr [rbp + 8]
	mov	rcx, qword ptr [rbp - 8]
	lea	rcx, [rcx + 8*rax]
	add	rcx, 16
	shl	r14d, 3
	mov	r8, r14
	call	memmove
	mov	rcx, qword ptr [rbp - 8]
	mov	rax, qword ptr [rbp + 8]
	jmp	.LBB5_18
.LBB5_16:
	mov	r8d, dword ptr [rbp - 24]
	mov	dword ptr [rdx], r8d
.LBB5_18:
	inc	esi
	mov	rdx, qword ptr [rbp]
	mov	qword ptr [rcx + 8*rax + 8], rdx
	mov	word ptr [rcx + 142], si
	mov	rax, qword ptr [r12]
	test	rax, rax
	je	.LBB5_19
	xor	ecx, ecx
	jmp	.LBB5_35
	.p2align	4
.LBB5_77:
	mov	rax, qword ptr [r12]
	mov	r13, qword ptr [rbp]
	mov	rcx, r13
	test	rax, rax
	mov	r15, qword ptr [rbp - 48]
	je	.LBB5_20
.LBB5_35:
	mov	r14d, dword ptr [rbp - 16]
	cmp	rcx, r13
	jne	.LBB5_79
	mov	r8, rbx
	mov	rsi, r15
	mov	rdx, r12
	mov	r12, rax
	mov	qword ptr [rbp], r13
	movzx	eax, word ptr [rdx + 140]
	movzx	r13d, ax
	movzx	r15d, word ptr [r12 + 142]
	cmp	r15, 11
	mov	qword ptr [rbp - 24], rbx
	jb	.LBB5_39
	cmp	ax, 5
	mov	dword ptr [rbp - 28], r14d
	jae	.LBB5_52
	mov	r14d, 4
	xor	ebx, ebx
	jmp	.LBB5_57
	.p2align	4
.LBB5_52:
	je	.LBB5_53
	cmp	r13d, 6
	jne	.LBB5_55
	mov	bl, 1
	mov	r14d, 5
	xor	r13d, r13d
	jmp	.LBB5_57
.LBB5_53:
	xor	ebx, ebx
	mov	r14, r13
	jmp	.LBB5_57
.LBB5_55:
	add	r13, -7
	mov	bl, 1
	mov	r14d, 6
	.p2align	4
.LBB5_57:
	call	_RNvCs1Y7DaGC1cwg_7___rustc35___rust_no_alloc_shim_is_unstable_v2
	mov	ecx, 240
	mov	edx, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc12___rust_alloc
	test	rax, rax
	je	.LBB5_80
	mov	rdi, rax
	mov	dword ptr [rbp - 60], ebx
	mov	qword ptr [rbp - 88], rsi
	mov	qword ptr [rdi], 0
	mov	word ptr [rdi + 142], 0
	movzx	eax, word ptr [r12 + 142]
	mov	rbx, r14
	not	rbx
	add	rbx, rax
	mov	word ptr [rdi + 142], bx
	cmp	rbx, 12
	mov	qword ptr [rbp - 48], rdi
	jae	.LBB5_59
	mov	rsi, rdi
	mov	qword ptr [rbp - 80], r13
	mov	r13, r15
	mov	rax, qword ptr [r12 + 8*r14 + 8]
	mov	qword ptr [rbp - 72], rax
	mov	eax, dword ptr [r12 + 4*r14 + 96]
	mov	dword ptr [rbp - 16], eax
	lea	r15d, [r14 + 1]
	lea	rdx, [r12 + 4*r15]
	add	rdx, 96
	lea	rcx, [rdi + 96]
	lea	r8, [4*rbx]
	call	memcpy
	lea	rdx, [r12 + 8*r15]
	add	rdx, 8
	lea	rcx, [rdi + 8]
	shl	rbx, 3
	mov	r8, rbx
	call	memcpy
	mov	word ptr [r12 + 142], r14w
	movzx	ebx, word ptr [rdi + 142]
	lea	r8, [rbx + 1]
	cmp	rbx, 12
	jae	.LBB5_61
	movzx	eax, r13w
	sub	eax, r14d
	cmp	eax, r8d
	jne	.LBB5_63
	mov	rdx, r12
	inc	qword ptr [rbp]
	lea	rcx, [rdi + 144]
	lea	rdx, [rdx + 8*r14]
	add	rdx, 152
	shl	r8d, 3
	call	memcpy
	xor	eax, eax
	.p2align	4
.LBB5_65:
	mov	rcx, rax
	cmp	rax, rbx
	adc	rax, 0
	mov	rdx, qword ptr [rsi + 8*rcx + 144]
	mov	qword ptr [rdx], rsi
	mov	word ptr [rdx + 140], cx
	cmp	rcx, rbx
	jae	.LBB5_67
	cmp	rax, rbx
	jbe	.LBB5_65
.LBB5_67:
	cmp	byte ptr [rbp - 60], 0
	cmove	rdi, r12
	movzx	r14d, word ptr [rdi + 142]
	mov	r13, qword ptr [rbp - 80]
	lea	rsi, [r13 + 1]
	mov	r15, r14
	sub	r15, r13
	jbe	.LBB5_68
	lea	rax, [rdi + 96]
	lea	rdx, [rdi + 4*r13]
	add	rdx, 96
	lea	rcx, [rax + 4*rsi]
	mov	ebx, r14d
	sub	ebx, r13d
	lea	r8d, [4*rbx]
	call	memmove
	mov	eax, dword ptr [rbp - 28]
	mov	dword ptr [rdi + 4*r13 + 96], eax
	lea	rdx, [rdi + 8*r13]
	add	rdx, 8
	lea	rcx, [rdi + 8*rsi]
	add	rcx, 8
	shl	ebx, 3
	mov	r8, rbx
	call	memmove
	mov	rax, qword ptr [rbp - 24]
	mov	qword ptr [rdi + 8*r13 + 8], rax
	lea	rdx, [rdi + 8*rsi]
	add	rdx, 144
	lea	rcx, [rdi + 8*r13]
	add	rcx, 160
	mov	r8, rbx
	call	memmove
	jmp	.LBB5_70
	.p2align	4
.LBB5_68:
	mov	eax, dword ptr [rbp - 28]
	mov	dword ptr [rdi + 4*r13 + 96], eax
	mov	rax, qword ptr [rbp - 24]
	mov	qword ptr [rdi + 8*r13 + 8], rax
.LBB5_70:
	mov	rbx, qword ptr [rbp - 72]
	lea	ecx, [r14 + 1]
	lea	rax, [r14 + 2]
	mov	rdx, qword ptr [rbp - 88]
	mov	qword ptr [rdi + 8*r13 + 152], rdx
	mov	word ptr [rdi + 142], cx
	cmp	rsi, rax
	jae	.LBB5_77
	sub	r14d, r13d
	inc	r14d
	and	r14d, 7
	je	.LBB5_75
	lea	rdx, [rdi + 8*r13]
	add	rdx, 152
	xor	ecx, ecx
	.p2align	4
.LBB5_73:
	mov	r8, qword ptr [rdx + 8*rcx]
	mov	qword ptr [r8], rdi
	lea	r9d, [rsi + rcx]
	mov	word ptr [r8 + 140], r9w
	inc	rcx
	cmp	r14, rcx
	jne	.LBB5_73
	add	rsi, rcx
.LBB5_75:
	cmp	r15, 7
	jb	.LBB5_77
	.p2align	4
.LBB5_76:
	mov	rcx, qword ptr [rdi + 8*rsi + 144]
	mov	qword ptr [rcx], rdi
	mov	word ptr [rcx + 140], si
	mov	rcx, qword ptr [rdi + 8*rsi + 152]
	mov	qword ptr [rcx], rdi
	lea	edx, [rsi + 1]
	mov	word ptr [rcx + 140], dx
	mov	rcx, qword ptr [rdi + 8*rsi + 160]
	mov	qword ptr [rcx], rdi
	lea	edx, [rsi + 2]
	mov	word ptr [rcx + 140], dx
	mov	rcx, qword ptr [rdi + 8*rsi + 168]
	mov	qword ptr [rcx], rdi
	lea	edx, [rsi + 3]
	mov	word ptr [rcx + 140], dx
	mov	rcx, qword ptr [rdi + 8*rsi + 176]
	mov	qword ptr [rcx], rdi
	lea	edx, [rsi + 4]
	mov	word ptr [rcx + 140], dx
	mov	rcx, qword ptr [rdi + 8*rsi + 184]
	mov	qword ptr [rcx], rdi
	lea	edx, [rsi + 5]
	mov	word ptr [rcx + 140], dx
	mov	rcx, qword ptr [rdi + 8*rsi + 192]
	mov	qword ptr [rcx], rdi
	lea	edx, [rsi + 6]
	mov	word ptr [rcx + 140], dx
	mov	rcx, qword ptr [rdi + 8*rsi + 200]
	mov	qword ptr [rcx], rdi
	lea	edx, [rsi + 7]
	mov	word ptr [rcx + 140], dx
	add	rsi, 8
	cmp	rsi, rax
	jne	.LBB5_76
	jmp	.LBB5_77
.LBB5_19:
	xor	r13d, r13d
.LBB5_20:
	mov	rax, qword ptr [rbp + 128]
	mov	rsi, qword ptr [rax]
	mov	rdi, qword ptr [rsi]
	test	rdi, rdi
	je	.LBB5_32
	mov	r14, rbx
	mov	rbx, qword ptr [rsi + 8]
	call	_RNvCs1Y7DaGC1cwg_7___rustc35___rust_no_alloc_shim_is_unstable_v2
	mov	ecx, 240
	mov	edx, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc12___rust_alloc
	test	rax, rax
	je	.LBB5_22
	mov	rcx, rax
	mov	qword ptr [rax], 0
	mov	word ptr [rax + 142], 0
	mov	qword ptr [rax + 144], rdi
	mov	rax, rbx
	inc	rax
	je	.LBB5_27
	mov	qword ptr [rdi], rcx
	mov	word ptr [rdi + 140], 0
	mov	qword ptr [rsi], rcx
	mov	qword ptr [rsi + 8], rax
	cmp	r13, rbx
	jne	.LBB5_31
	mov	word ptr [rcx + 142], 1
	mov	eax, dword ptr [rbp - 16]
	mov	dword ptr [rcx + 96], eax
	mov	qword ptr [rcx + 8], r14
	mov	qword ptr [rcx + 152], r15
	mov	qword ptr [r15], rcx
	mov	word ptr [r15 + 140], 1
	mov	r12, qword ptr [rbp - 8]
	mov	rcx, qword ptr [rbp - 56]
.LBB5_44:
	mov	rbx, qword ptr [rbp + 8]
	mov	rax, qword ptr [rbp - 40]
.LBB5_25:
	mov	qword ptr [rcx], r12
	mov	qword ptr [rcx + 8], rax
	mov	qword ptr [rcx + 16], rbx
	mov	rax, rcx
	.seh_startepilogue
	add	rsp, 152
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
.LBB5_39:
	lea	edx, [r15 + 1]
	lea	rbx, [r13 + 1]
	cmp	ax, r15w
	jae	.LBB5_40
	lea	rax, [r12 + 96]
	mov	dword ptr [rbp - 16], edx
	lea	rdx, [r12 + 4*r13]
	add	rdx, 96
	lea	rcx, [rax + 4*rbx]
	mov	rdi, r15
	sub	rdi, r13
	lea	r8, [4*rdi]
	call	memmove
	mov	dword ptr [r12 + 4*r13 + 96], r14d
	mov	qword ptr [rbp], r15
	lea	r15d, [8*r13]
	lea	rdx, [r12 + r15]
	add	rdx, 8
	lea	r14d, [8*rbx]
	lea	rcx, [r12 + r14]
	add	rcx, 8
	shl	rdi, 3
	mov	r8, rdi
	call	memmove
	mov	rax, qword ptr [rbp - 24]
	mov	qword ptr [r12 + r15 + 8], rax
	lea	rdx, [r12 + r14]
	add	rdx, 144
	lea	rcx, [r12 + r15]
	add	rcx, 160
	mov	r15, qword ptr [rbp]
	mov	r8, rdi
	call	memmove
	mov	edx, dword ptr [rbp - 16]
	jmp	.LBB5_42
.LBB5_40:
	mov	dword ptr [r12 + 4*r13 + 96], r14d
	mov	qword ptr [r12 + 8*r13 + 8], r8
.LBB5_42:
	mov	rcx, qword ptr [rbp - 56]
	lea	rax, [r15 + 2]
	mov	qword ptr [r12 + 8*r13 + 152], rsi
	mov	word ptr [r12 + 142], dx
	cmp	ebx, eax
	jae	.LBB5_43
	mov	r11, rcx
	mov	ecx, r15d
	sub	ecx, r13d
	inc	ecx
	sub	r15, r13
	and	ecx, 7
	je	.LBB5_49
	lea	r8, [r12 + 8*r13]
	add	r8, 152
	xor	edx, edx
	.p2align	4
.LBB5_47:
	mov	r9, qword ptr [r8 + 8*rdx]
	mov	qword ptr [r9], r12
	lea	r10d, [rbx + rdx]
	mov	word ptr [r9 + 140], r10w
	inc	rdx
	cmp	rcx, rdx
	jne	.LBB5_47
	add	rbx, rdx
.LBB5_49:
	cmp	r15, 7
	jb	.LBB5_50
	.p2align	4
.LBB5_51:
	mov	rcx, qword ptr [r12 + 8*rbx + 144]
	mov	qword ptr [rcx], r12
	mov	word ptr [rcx + 140], bx
	mov	rcx, qword ptr [r12 + 8*rbx + 152]
	mov	qword ptr [rcx], r12
	lea	edx, [rbx + 1]
	mov	word ptr [rcx + 140], dx
	mov	rcx, qword ptr [r12 + 8*rbx + 160]
	mov	qword ptr [rcx], r12
	lea	edx, [rbx + 2]
	mov	word ptr [rcx + 140], dx
	mov	rcx, qword ptr [r12 + 8*rbx + 168]
	mov	qword ptr [rcx], r12
	lea	edx, [rbx + 3]
	mov	word ptr [rcx + 140], dx
	mov	rcx, qword ptr [r12 + 8*rbx + 176]
	mov	qword ptr [rcx], r12
	lea	edx, [rbx + 4]
	mov	word ptr [rcx + 140], dx
	mov	rcx, qword ptr [r12 + 8*rbx + 184]
	mov	qword ptr [rcx], r12
	lea	edx, [rbx + 5]
	mov	word ptr [rcx + 140], dx
	mov	rcx, qword ptr [r12 + 8*rbx + 192]
	mov	qword ptr [rcx], r12
	lea	edx, [rbx + 6]
	mov	word ptr [rcx + 140], dx
	mov	rcx, qword ptr [r12 + 8*rbx + 200]
	mov	qword ptr [rcx], r12
	lea	edx, [rbx + 7]
	mov	word ptr [rcx + 140], dx
	add	rbx, 8
	cmp	rbx, rax
	jne	.LBB5_51
.LBB5_50:
	mov	r12, qword ptr [rbp - 8]
	mov	rcx, r11
	jmp	.LBB5_44
.LBB5_43:
	mov	r12, qword ptr [rbp - 8]
	jmp	.LBB5_44
.LBB5_59:
.Ltmp2:
	lea	r9, [rip + anon.aad39224a8af322786f47808c843ac01.11]
	mov	r8d, 11
	xor	ecx, ecx
	mov	rdx, rbx
	call	_ZN4core5slice5index16slice_index_fail17h8c7481dda8a9beeeE
.Ltmp3:
	jmp	.LBB5_13
.LBB5_61:
.Ltmp4:
	lea	r9, [rip + anon.aad39224a8af322786f47808c843ac01.12]
	mov	rdx, r8
	mov	r8d, 12
	xor	ecx, ecx
	call	_ZN4core5slice5index16slice_index_fail17h8c7481dda8a9beeeE
.Ltmp5:
	jmp	.LBB5_13
.LBB5_79:
	lea	rcx, [rip + anon.aad39224a8af322786f47808c843ac01.13]
	lea	r8, [rip + anon.aad39224a8af322786f47808c843ac01.14]
	mov	edx, 53
	call	_ZN4core9panicking5panic17hf15e34450baf3f00E
.LBB5_80:
	mov	ecx, 8
	mov	edx, 240
	call	_ZN5alloc5alloc18handle_alloc_error17hb33693e6d983f358E
.LBB5_63:
.Ltmp6:
	lea	rcx, [rip + anon.aad39224a8af322786f47808c843ac01.9]
	lea	r8, [rip + anon.aad39224a8af322786f47808c843ac01.10]
	mov	edx, 40
	call	_ZN4core9panicking5panic17hf15e34450baf3f00E
.Ltmp7:
	jmp	.LBB5_13
.LBB5_12:
.Ltmp0:
	mov	qword ptr [rbp - 48], rdi
	lea	r9, [rip + anon.aad39224a8af322786f47808c843ac01.11]
	mov	r8d, 11
	xor	ecx, ecx
	mov	rdx, r14
	call	_ZN4core5slice5index16slice_index_fail17h8c7481dda8a9beeeE
.Ltmp1:
	jmp	.LBB5_13
.LBB5_78:
	mov	ecx, 8
	mov	edx, 144
	call	_ZN5alloc5alloc18handle_alloc_error17hb33693e6d983f358E
.LBB5_32:
	lea	rcx, [rip + anon.aad39224a8af322786f47808c843ac01.1]
	call	_ZN4core6option13unwrap_failed17ha7c10e255df7ffe2E
.LBB5_22:
.Ltmp10:
	mov	ecx, 8
	mov	edx, 240
	call	_ZN5alloc5alloc18handle_alloc_error17hb33693e6d983f358E
.Ltmp11:
	jmp	.LBB5_13
.LBB5_27:
.Ltmp8:
	mov	qword ptr [rbp], rcx
	lea	rcx, [rip + anon.aad39224a8af322786f47808c843ac01.8]
	call	_ZN4core6option13unwrap_failed17ha7c10e255df7ffe2E
.Ltmp9:
.LBB5_13:
	ud2
.LBB5_31:
	lea	rcx, [rip + anon.aad39224a8af322786f47808c843ac01.5]
	lea	r8, [rip + anon.aad39224a8af322786f47808c843ac01.6]
	mov	edx, 48
	call	_ZN4core9panicking5panic17hf15e34450baf3f00E
	int3
	.seh_handlerdata
	.long	$cppxdata$_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E@IMGREL
	.section	.text,"xr",one_only,_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E,unique,5
	.seh_endproc
	.def	"?dtor$14@?0?_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$14@?0?_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E@4HA":
.seh_proc "?dtor$14@?0?_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E@4HA"
.LBB5_14:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	mov	edx, 144
	mov	r8d, 8
	mov	rcx, qword ptr [rbp - 48]
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	nop
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E,unique,5
	.seh_endproc
	.def	"?dtor$28@?0?_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$28@?0?_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E@4HA":
.seh_proc "?dtor$28@?0?_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E@4HA"
.LBB5_28:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	mov	edx, 240
	mov	r8d, 8
	mov	rcx, qword ptr [rbp]
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	nop
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E,unique,5
	.seh_endproc
	.def	"?dtor$29@?0?_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$29@?0?_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E@4HA":
.seh_proc "?dtor$29@?0?_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E@4HA"
.LBB5_29:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	ud2
	.seh_handlerdata
	.section	.text,"xr",one_only,_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E,unique,5
	.seh_endproc
	.def	"?dtor$81@?0?_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$81@?0?_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E@4HA":
.seh_proc "?dtor$81@?0?_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E@4HA"
.LBB5_81:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	mov	edx, 240
	mov	r8d, 8
	mov	rcx, qword ptr [rbp - 48]
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	nop
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
.Lfunc_end0:
	.seh_handlerdata
	.section	.text,"xr",one_only,_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E,unique,5
	.seh_endproc
	.section	.xdata,"dr",associative,_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E,unique,0
	.p2align	2, 0x0
$cppxdata$_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E:
	.long	429065506
	.long	4
	.long	$stateUnwindMap$_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E@IMGREL
	.long	0
	.long	0
	.long	9
	.long	$ip2state$_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E@IMGREL
	.long	144
	.long	0
	.long	1
$stateUnwindMap$_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E:
	.long	-1
	.long	"?dtor$14@?0?_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E@4HA"@IMGREL
	.long	-1
	.long	"?dtor$29@?0?_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E@4HA"@IMGREL
	.long	1
	.long	"?dtor$28@?0?_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E@4HA"@IMGREL
	.long	-1
	.long	"?dtor$81@?0?_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E@4HA"@IMGREL
$ip2state$_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E:
	.long	.Lfunc_begin0@IMGREL
	.long	-1
	.long	.Ltmp2@IMGREL+1
	.long	3
	.long	.Ltmp5@IMGREL+1
	.long	-1
	.long	.Ltmp6@IMGREL+1
	.long	3
	.long	.Ltmp0@IMGREL+1
	.long	0
	.long	.Ltmp1@IMGREL+1
	.long	-1
	.long	.Ltmp10@IMGREL+1
	.long	1
	.long	.Ltmp8@IMGREL+1
	.long	2
	.long	.Ltmp9@IMGREL+1
	.long	-1
	.section	.text,"xr",one_only,_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E,unique,5

	.def	_ZN5alloc11collections5btree4node21LeafNode$LT$K$C$V$GT$3new17hc830ed13386f3bf5E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc11collections5btree4node21LeafNode$LT$K$C$V$GT$3new17hc830ed13386f3bf5E,unique,6
	.globl	_ZN5alloc11collections5btree4node21LeafNode$LT$K$C$V$GT$3new17hc830ed13386f3bf5E
	.p2align	4
_ZN5alloc11collections5btree4node21LeafNode$LT$K$C$V$GT$3new17hc830ed13386f3bf5E:
.seh_proc _ZN5alloc11collections5btree4node21LeafNode$LT$K$C$V$GT$3new17hc830ed13386f3bf5E
	sub	rsp, 40
	.seh_stackalloc 40
	.seh_endprologue
	call	_RNvCs1Y7DaGC1cwg_7___rustc35___rust_no_alloc_shim_is_unstable_v2
	mov	ecx, 144
	mov	edx, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc12___rust_alloc
	test	rax, rax
	je	.LBB6_2
	mov	qword ptr [rax], 0
	mov	word ptr [rax + 142], 0
	.seh_startepilogue
	add	rsp, 40
	.seh_endepilogue
	ret
.LBB6_2:
	mov	ecx, 8
	mov	edx, 144
	call	_ZN5alloc5alloc18handle_alloc_error17hb33693e6d983f358E
	int3
	.seh_endproc

	.def	_ZN5alloc11collections5btree6search142_$LT$impl$u20$alloc..collections..btree..node..NodeRef$LT$BorrowType$C$K$C$V$C$alloc..collections..btree..node..marker..LeafOrInternal$GT$$GT$11search_tree17ha21c574526f95f8dE;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc11collections5btree6search142_$LT$impl$u20$alloc..collections..btree..node..NodeRef$LT$BorrowType$C$K$C$V$C$alloc..collections..btree..node..marker..LeafOrInternal$GT$$GT$11search_tree17ha21c574526f95f8dE,unique,7
	.globl	_ZN5alloc11collections5btree6search142_$LT$impl$u20$alloc..collections..btree..node..NodeRef$LT$BorrowType$C$K$C$V$C$alloc..collections..btree..node..marker..LeafOrInternal$GT$$GT$11search_tree17ha21c574526f95f8dE
	.p2align	4
_ZN5alloc11collections5btree6search142_$LT$impl$u20$alloc..collections..btree..node..NodeRef$LT$BorrowType$C$K$C$V$C$alloc..collections..btree..node..marker..LeafOrInternal$GT$$GT$11search_tree17ha21c574526f95f8dE:
.seh_proc _ZN5alloc11collections5btree6search142_$LT$impl$u20$alloc..collections..btree..node..NodeRef$LT$BorrowType$C$K$C$V$C$alloc..collections..btree..node..marker..LeafOrInternal$GT$$GT$11search_tree17ha21c574526f95f8dE
	push	rsi
	.seh_pushreg rsi
	push	rbx
	.seh_pushreg rbx
	.seh_endprologue
	mov	rax, rcx
	mov	ecx, dword ptr [r9]
.LBB7_1:
	movzx	r10d, word ptr [rdx + 142]
	mov	r11d, r10d
	shl	r11d, 2
	mov	r9, -1
	.p2align	4
.LBB7_2:
	test	r11, r11
	je	.LBB7_3
	cmp	ecx, dword ptr [rdx + 4*r9 + 100]
	setl	sil
	setg	bl
	sub	bl, sil
	inc	r9
	add	r11, -4
	cmp	bl, 1
	je	.LBB7_2
	movzx	r10d, bl
	test	r10d, r10d
	je	.LBB7_8
	mov	r10, r8
	sub	r10, 1
	jae	.LBB7_10
	jmp	.LBB7_7
	.p2align	4
.LBB7_3:
	mov	r9, r10
	mov	r10, r8
	sub	r10, 1
	jb	.LBB7_7
.LBB7_10:
	mov	rdx, qword ptr [rdx + 8*r9 + 144]
	mov	r8, r10
	jmp	.LBB7_1
.LBB7_8:
	xor	ecx, ecx
.LBB7_9:
	mov	qword ptr [rax + 8], rdx
	mov	qword ptr [rax + 16], r8
	mov	qword ptr [rax + 24], r9
	mov	qword ptr [rax], rcx
	.seh_startepilogue
	pop	rbx
	pop	rsi
	.seh_endepilogue
	ret
.LBB7_7:
	mov	ecx, 1
	jmp	.LBB7_9
	.seh_endproc

	.def	_ZN5alloc11collections5btree8navigate263_$LT$impl$u20$alloc..collections..btree..node..Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Dying$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$$GT$16deallocating_end17h5b3fdc3e6f940aedE;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc11collections5btree8navigate263_$LT$impl$u20$alloc..collections..btree..node..Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Dying$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$$GT$16deallocating_end17h5b3fdc3e6f940aedE,unique,8
	.globl	_ZN5alloc11collections5btree8navigate263_$LT$impl$u20$alloc..collections..btree..node..Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Dying$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$$GT$16deallocating_end17h5b3fdc3e6f940aedE
	.p2align	4
_ZN5alloc11collections5btree8navigate263_$LT$impl$u20$alloc..collections..btree..node..Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Dying$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$$GT$16deallocating_end17h5b3fdc3e6f940aedE:
.seh_proc _ZN5alloc11collections5btree8navigate263_$LT$impl$u20$alloc..collections..btree..node..Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Dying$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$$GT$16deallocating_end17h5b3fdc3e6f940aedE
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 32
	.seh_stackalloc 32
	.seh_endprologue
	mov	rax, rcx
	mov	rcx, qword ptr [rcx]
	mov	rax, qword ptr [rax + 8]
	mov	rdx, qword ptr [rcx]
	test	rdx, rdx
	je	.LBB8_1
	mov	edi, 144
	.p2align	4
.LBB8_3:
	mov	rsi, rdx
	lea	rbx, [rax + 1]
	test	rax, rax
	mov	edx, 240
	cmove	rdx, rdi
	mov	r8d, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	mov	rdx, qword ptr [rsi]
	mov	rcx, rsi
	mov	rax, rbx
	test	rdx, rdx
	jne	.LBB8_3
	jmp	.LBB8_4
.LBB8_1:
	mov	rbx, rax
	mov	rsi, rcx
.LBB8_4:
	test	rbx, rbx
	mov	eax, 144
	mov	edx, 240
	cmove	rdx, rax
	mov	r8d, 8
	mov	rcx, rsi
	.seh_startepilogue
	add	rsp, 32
	pop	rbx
	pop	rdi
	pop	rsi
	.seh_endepilogue
	jmp	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	.seh_endproc

	.def	_ZN5alloc11collections5btree8navigate263_$LT$impl$u20$alloc..collections..btree..node..Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Dying$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$$GT$17deallocating_next17ha067eda7ab2c03beE;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc11collections5btree8navigate263_$LT$impl$u20$alloc..collections..btree..node..Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Dying$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$$GT$17deallocating_next17ha067eda7ab2c03beE,unique,9
	.globl	_ZN5alloc11collections5btree8navigate263_$LT$impl$u20$alloc..collections..btree..node..Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Dying$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$$GT$17deallocating_next17ha067eda7ab2c03beE
	.p2align	4
_ZN5alloc11collections5btree8navigate263_$LT$impl$u20$alloc..collections..btree..node..Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Dying$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$$GT$17deallocating_next17ha067eda7ab2c03beE:
.seh_proc _ZN5alloc11collections5btree8navigate263_$LT$impl$u20$alloc..collections..btree..node..Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Dying$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$$GT$17deallocating_next17ha067eda7ab2c03beE
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 32
	.seh_stackalloc 32
	.seh_endprologue
	mov	rsi, rcx
	mov	rcx, qword ptr [rdx]
	mov	rax, qword ptr [rdx + 8]
	mov	rdi, qword ptr [rdx + 16]
	movzx	edx, word ptr [rcx + 142]
	cmp	rdi, rdx
	jae	.LBB9_4
	mov	r14, rax
	mov	rbx, rcx
	jmp	.LBB9_2
.LBB9_4:
	mov	r15d, 144
	.p2align	4
.LBB9_5:
	mov	rbx, qword ptr [rcx]
	test	rbx, rbx
	je	.LBB9_15
	lea	r14, [rax + 1]
	movzx	edi, word ptr [rcx + 140]
	test	rax, rax
	mov	edx, 240
	cmove	rdx, r15
	mov	r8d, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	mov	rcx, rbx
	mov	rax, r14
	cmp	di, word ptr [rbx + 142]
	jae	.LBB9_5
.LBB9_2:
	test	r14, r14
	je	.LBB9_3
	lea	rax, [rbx + 8*rdi]
	add	rax, 152
	mov	rdx, r14
	and	rdx, 7
	je	.LBB9_8
	xor	r9d, r9d
	.p2align	4
.LBB9_10:
	mov	rcx, qword ptr [rax]
	lea	rax, [rcx + 144]
	inc	r9
	cmp	rdx, r9
	jne	.LBB9_10
	mov	r8, r14
	sub	r8, r9
	xor	edx, edx
	cmp	r14, 8
	jae	.LBB9_13
	jmp	.LBB9_14
.LBB9_3:
	lea	rdx, [rdi + 1]
	mov	rcx, rbx
	jmp	.LBB9_14
.LBB9_15:
	test	rax, rax
	mov	eax, 144
	mov	edx, 240
	cmove	rdx, rax
	mov	r8d, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	mov	qword ptr [rsi], 0
	jmp	.LBB9_16
.LBB9_8:
	mov	r8, r14
	xor	edx, edx
	cmp	r14, 8
	jb	.LBB9_14
	.p2align	4
.LBB9_13:
	mov	rax, qword ptr [rax]
	mov	rax, qword ptr [rax + 144]
	mov	rax, qword ptr [rax + 144]
	mov	rax, qword ptr [rax + 144]
	mov	rax, qword ptr [rax + 144]
	mov	rax, qword ptr [rax + 144]
	mov	rax, qword ptr [rax + 144]
	mov	rcx, qword ptr [rax + 144]
	lea	rax, [rcx + 144]
	add	r8, -8
	jne	.LBB9_13
.LBB9_14:
	mov	qword ptr [rsi], rcx
	mov	qword ptr [rsi + 8], 0
	mov	qword ptr [rsi + 16], rdx
	mov	qword ptr [rsi + 24], rbx
	mov	qword ptr [rsi + 32], r14
	mov	qword ptr [rsi + 40], rdi
.LBB9_16:
	mov	rax, rsi
	.seh_startepilogue
	add	rsp, 32
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r14
	pop	r15
	.seh_endepilogue
	ret
	.seh_endproc

	.section	.rdata,"dr",one_only,anon.aad39224a8af322786f47808c843ac01.0,unique,10
anon.aad39224a8af322786f47808c843ac01.0:
	.asciz	"C:\\Users\\Lize\\.rustup\\toolchains\\stable-x86_64-pc-windows-msvc\\lib/rustlib/src/rust\\library\\alloc\\src\\collections\\btree\\map\\entry.rs"

	.section	.rdata,"dr",one_only,anon.aad39224a8af322786f47808c843ac01.1,unique,11
	.p2align	3, 0x0
anon.aad39224a8af322786f47808c843ac01.1:
	.quad	anon.aad39224a8af322786f47808c843ac01.0
	.asciz	"\204\000\000\000\000\000\000\000\240\001\000\000.\000\000"

	.section	.rdata,"dr",one_only,anon.aad39224a8af322786f47808c843ac01.2.llvm.3608783730509214694,unique,12
	.globl	anon.aad39224a8af322786f47808c843ac01.2.llvm.3608783730509214694
anon.aad39224a8af322786f47808c843ac01.2.llvm.3608783730509214694:
	.ascii	"assertion failed: idx < CAPACITY"

	.section	.rdata,"dr",one_only,anon.aad39224a8af322786f47808c843ac01.3.llvm.3608783730509214694,unique,13
	.globl	anon.aad39224a8af322786f47808c843ac01.3.llvm.3608783730509214694
anon.aad39224a8af322786f47808c843ac01.3.llvm.3608783730509214694:
	.asciz	"C:\\Users\\Lize\\.rustup\\toolchains\\stable-x86_64-pc-windows-msvc\\lib/rustlib/src/rust\\library\\alloc\\src\\collections\\btree\\node.rs"

	.section	.rdata,"dr",one_only,anon.aad39224a8af322786f47808c843ac01.4.llvm.3608783730509214694,unique,14
	.globl	anon.aad39224a8af322786f47808c843ac01.4.llvm.3608783730509214694
	.p2align	3, 0x0
anon.aad39224a8af322786f47808c843ac01.4.llvm.3608783730509214694:
	.quad	anon.aad39224a8af322786f47808c843ac01.3.llvm.3608783730509214694
	.asciz	"\177\000\000\000\000\000\000\000\236\002\000\000\t\000\000"

	.section	.rdata,"dr",one_only,anon.aad39224a8af322786f47808c843ac01.5,unique,15
anon.aad39224a8af322786f47808c843ac01.5:
	.ascii	"assertion failed: edge.height == self.height - 1"

	.section	.rdata,"dr",one_only,anon.aad39224a8af322786f47808c843ac01.6,unique,16
	.p2align	3, 0x0
anon.aad39224a8af322786f47808c843ac01.6:
	.quad	anon.aad39224a8af322786f47808c843ac01.3.llvm.3608783730509214694
	.asciz	"\177\000\000\000\000\000\000\000\266\002\000\000\t\000\000"

	.section	.rdata,"dr",one_only,anon.aad39224a8af322786f47808c843ac01.8,unique,17
	.p2align	3, 0x0
anon.aad39224a8af322786f47808c843ac01.8:
	.quad	anon.aad39224a8af322786f47808c843ac01.3.llvm.3608783730509214694
	.asciz	"\177\000\000\000\000\000\000\000\360\000\000\000M\000\000"

	.section	.rdata,"dr",one_only,anon.aad39224a8af322786f47808c843ac01.9,unique,18
anon.aad39224a8af322786f47808c843ac01.9:
	.ascii	"assertion failed: src.len() == dst.len()"

	.section	.rdata,"dr",one_only,anon.aad39224a8af322786f47808c843ac01.10,unique,19
	.p2align	3, 0x0
anon.aad39224a8af322786f47808c843ac01.10:
	.quad	anon.aad39224a8af322786f47808c843ac01.3.llvm.3608783730509214694
	.asciz	"\177\000\000\000\000\000\000\000T\007\000\000\005\000\000"

	.section	.rdata,"dr",one_only,anon.aad39224a8af322786f47808c843ac01.11,unique,20
	.p2align	3, 0x0
anon.aad39224a8af322786f47808c843ac01.11:
	.quad	anon.aad39224a8af322786f47808c843ac01.3.llvm.3608783730509214694
	.asciz	"\177\000\000\000\000\000\000\000\320\004\000\000#\000\000"

	.section	.rdata,"dr",one_only,anon.aad39224a8af322786f47808c843ac01.12,unique,21
	.p2align	3, 0x0
anon.aad39224a8af322786f47808c843ac01.12:
	.quad	anon.aad39224a8af322786f47808c843ac01.3.llvm.3608783730509214694
	.asciz	"\177\000\000\000\000\000\000\000\023\005\000\000$\000\000"

	.section	.rdata,"dr",one_only,anon.aad39224a8af322786f47808c843ac01.13,unique,22
anon.aad39224a8af322786f47808c843ac01.13:
	.ascii	"assertion failed: edge.height == self.node.height - 1"

	.section	.rdata,"dr",one_only,anon.aad39224a8af322786f47808c843ac01.14,unique,23
	.p2align	3, 0x0
anon.aad39224a8af322786f47808c843ac01.14:
	.quad	anon.aad39224a8af322786f47808c843ac01.3.llvm.3608783730509214694
	.asciz	"\177\000\000\000\000\000\000\000\003\004\000\000\t\000\000"

	.globl	_ZN5alloc11collections5btree6search142_$LT$impl$u20$alloc..collections..btree..node..NodeRef$LT$BorrowType$C$K$C$V$C$alloc..collections..btree..node..marker..LeafOrInternal$GT$$GT$11search_tree17hafac51ab5c7e5dd1E
	.def	_ZN5alloc11collections5btree6search142_$LT$impl$u20$alloc..collections..btree..node..NodeRef$LT$BorrowType$C$K$C$V$C$alloc..collections..btree..node..marker..LeafOrInternal$GT$$GT$11search_tree17hafac51ab5c7e5dd1E;
	.scl	2;
	.type	32;
	.endef
_ZN5alloc11collections5btree6search142_$LT$impl$u20$alloc..collections..btree..node..NodeRef$LT$BorrowType$C$K$C$V$C$alloc..collections..btree..node..marker..LeafOrInternal$GT$$GT$11search_tree17hafac51ab5c7e5dd1E = _ZN5alloc11collections5btree6search142_$LT$impl$u20$alloc..collections..btree..node..NodeRef$LT$BorrowType$C$K$C$V$C$alloc..collections..btree..node..marker..LeafOrInternal$GT$$GT$11search_tree17ha21c574526f95f8dE
